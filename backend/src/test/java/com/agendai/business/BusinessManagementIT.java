package com.agendai.business;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.PostgresIntegrationTest;
import com.agendai.support.WebClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BusinessManagementIT extends PostgresIntegrationTest {

    @Test
    void creatorBecomesAdminWithDefaultsAndGeneratedSlug() {
        WebClient owner = registeredAndLoggedIn(uniqueEmail());
        JsonNode created = assertStatus(owner.post("/api/v1/businesses", Map.of(
                "name", "Barbearia São João", "category", "BARBERSHOP")), 201).json();

        assertThat(created.path("slug").asText()).startsWith("barbearia-sao-joao");
        assertThat(created.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(created.path("timezone").asText()).isEqualTo("America/Sao_Paulo");
        assertThat(created.path("myRole").asText()).isEqualTo("ADMIN");
        String id = created.path("id").asText();

        JsonNode me = assertStatus(owner.get("/api/v1/me"), 200).json();
        assertThat(me.path("memberships").get(0).path("businessId").asText()).isEqualTo(id);
        assertThat(me.path("memberships").get(0).path("role").asText()).isEqualTo("ADMIN");

        JsonNode settings = assertStatus(owner.get("/api/v1/businesses/" + id + "/settings"), 200).json();
        assertThat(settings.path("slotStepMinutes").asInt()).isEqualTo(15);
        assertThat(assertStatus(owner.get("/api/v1/businesses/" + id + "/working-hours"), 200).json()).hasSize(6);
    }

    @Test
    void updatesDataSlugStatusAndSettings() {
        WebClient owner = registeredAndLoggedIn(uniqueEmail());
        String id = createBusiness(owner, "Salão Bela");
        String slug = "salao-bela-" + System.nanoTime();

        JsonNode updated = assertStatus(owner.put("/api/v1/businesses/" + id, Map.of(
                "name", "Salão Bela Vista", "category", "BEAUTY_SALON", "slug", slug,
                "status", "PAUSED", "timezone", "America/Manaus")), 200).json();
        assertThat(updated.path("name").asText()).isEqualTo("Salão Bela Vista");
        assertThat(updated.path("slug").asText()).isEqualTo(slug);
        assertThat(updated.path("status").asText()).isEqualTo("PAUSED");
        assertThat(updated.path("timezone").asText()).isEqualTo("America/Manaus");

        assertStatus(owner.put("/api/v1/businesses/" + id + "/settings", Map.of(
                "minAdvanceMinutes", 30, "maxAdvanceDays", 90, "cancelDeadlineMinutes", 240, "slotStepMinutes", 30)), 200);
        WebClient.Response badStep = owner.put("/api/v1/businesses/" + id + "/settings", Map.of(
                "minAdvanceMinutes", 30, "maxAdvanceDays", 90, "cancelDeadlineMinutes", 240, "slotStepMinutes", 7));
        assertThat(badStep.status()).isEqualTo(400);
    }

    @Test
    void rejectsTakenSlugAndInvalidTimezone() {
        WebClient owner = registeredAndLoggedIn(uniqueEmail());
        String slug = "unico-" + System.nanoTime();
        assertStatus(owner.post("/api/v1/businesses", Map.of("name", "Primeiro", "category", "OTHER", "slug", slug)), 201);

        WebClient.Response taken = owner.post("/api/v1/businesses", Map.of("name", "Segundo", "category", "OTHER", "slug", slug));
        assertThat(taken.status()).isEqualTo(409);
        assertThat(taken.code()).isEqualTo("SLUG_TAKEN");

        WebClient.Response tz = owner.post("/api/v1/businesses", Map.of("name", "Terceiro", "category", "OTHER",
                "timezone", "Marte/Olympus"));
        assertThat(tz.code()).isEqualTo("INVALID_TIMEZONE");
    }

    @Test
    void limitsBusinessesPerUser() {
        WebClient owner = registeredAndLoggedIn(uniqueEmail());
        for (int i = 0; i < 5; i++) {
            createBusiness(owner, "Negócio " + i);
        }
        WebClient.Response sixth = owner.post("/api/v1/businesses", Map.of("name", "Sexto", "category", "OTHER"));
        assertThat(sixth.status()).isEqualTo(422);
        assertThat(sixth.code()).isEqualTo("BUSINESS_LIMIT");
    }

    @Test
    void replacesWorkingHoursAndRejectsOverlaps() {
        WebClient owner = registeredAndLoggedIn(uniqueEmail());
        String id = createBusiness(owner, "Clínica Horários");
        String path = "/api/v1/businesses/" + id + "/working-hours";

        List<Map<String, Object>> week = List.of(
                Map.of("dayOfWeek", 1, "start", "08:00", "end", "12:00"),
                Map.of("dayOfWeek", 1, "start", "13:00", "end", "19:30"),
                Map.of("dayOfWeek", 3, "start", "10:00", "end", "16:00"));
        JsonNode saved = assertStatus(owner.put(path, Map.of("ranges", week)), 200).json();
        assertThat(saved).hasSize(3);
        assertThat(saved.get(1).path("end").asText()).startsWith("19:30");

        WebClient.Response overlap = owner.put(path, Map.of("ranges", List.of(
                Map.of("dayOfWeek", 2, "start", "08:00", "end", "12:00"),
                Map.of("dayOfWeek", 2, "start", "11:00", "end", "15:00"))));
        assertThat(overlap.code()).isEqualTo("INVALID_WORKING_HOURS");

        WebClient.Response inverted = owner.put(path, Map.of("ranges", List.of(
                Map.of("dayOfWeek", 2, "start", "18:00", "end", "08:00"))));
        assertThat(inverted.code()).isEqualTo("INVALID_WORKING_HOURS");

        WebClient.Response badDay = owner.put(path, Map.of("ranges", List.of(
                Map.of("dayOfWeek", 8, "start", "08:00", "end", "09:00"))));
        assertThat(badDay.status()).isEqualTo(400);

        // A grade anterior permanece intacta após as tentativas inválidas.
        assertThat(assertStatus(owner.get(path), 200).json()).hasSize(3);
    }

    @Test
    void lastAdminCannotBeRemoved() {
        String ownerEmail = uniqueEmail();
        WebClient owner = registeredAndLoggedIn(ownerEmail);
        String id = createBusiness(owner, "Único Admin");
        String ownerId = assertStatus(owner.get("/api/v1/me"), 200).json().path("id").asText();

        WebClient.Response res = owner.delete("/api/v1/businesses/" + id + "/members/" + ownerId);
        assertThat(res.status()).isEqualTo(409);
        assertThat(res.code()).isEqualTo("LAST_ADMIN");
    }
}
