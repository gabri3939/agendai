package com.agendai.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.PostgresIntegrationTest;
import com.agendai.support.WebClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CatalogIT extends PostgresIntegrationTest {

    WebClient admin;
    String businessId;
    String base;

    @BeforeEach
    void setUp() {
        admin = registeredAndLoggedIn(uniqueEmail());
        businessId = createBusiness(admin, "Estúdio Catálogo");
        base = "/api/v1/businesses/" + businessId;
    }

    @Test
    void createsServiceWithPriceDurationBufferAndProfessionals() {
        String ana = createProfessional(admin, businessId, "Ana Souza");
        JsonNode s = assertStatus(admin.post(base + "/services", Map.of(
                "name", "Limpeza de pele", "priceCents", 18000, "durationMinutes", 60, "bufferMinutes", 15,
                "category", "Estética", "professionalIds", List.of(ana))), 201).json();

        assertThat(s.path("priceCents").asInt()).isEqualTo(18000);
        assertThat(s.path("durationMinutes").asInt()).isEqualTo(60);
        assertThat(s.path("bufferMinutes").asInt()).isEqualTo(15);
        assertThat(s.path("active").asBoolean()).isTrue();
        assertThat(s.path("professionalIds").get(0).asText()).isEqualTo(ana);

        JsonNode pros = assertStatus(admin.get(base + "/professionals"), 200).json();
        assertThat(pros.get(0).path("serviceIds").get(0).asText()).isEqualTo(s.path("id").asText());
    }

    @Test
    void validatesServiceRules() {
        assertThat(admin.post(base + "/services", Map.of("name", "Corte", "priceCents", -1, "durationMinutes", 30)).status())
                .isEqualTo(400);
        assertThat(admin.post(base + "/services", Map.of("name", "Corte", "priceCents", 100, "durationMinutes", 2)).status())
                .isEqualTo(400);
        assertThat(admin.post(base + "/services", Map.of("name", "Corte", "priceCents", 100, "durationMinutes", 32)).status())
                .isEqualTo(400);

        createService(admin, businessId, "Corte", 5000, 30);
        WebClient.Response dup = admin.post(base + "/services", Map.of("name", "CORTE", "priceCents", 100, "durationMinutes", 30));
        assertThat(dup.code()).isEqualTo("DUPLICATE_NAME");
    }

    @Test
    void updatesAndDeactivatesService() {
        String id = createService(admin, businessId, "Barba", 3000, 30);
        JsonNode updated = assertStatus(admin.put(base + "/services/" + id, Map.of(
                "name", "Barba completa", "priceCents", 4000, "durationMinutes", 45, "active", false)), 200).json();
        assertThat(updated.path("priceCents").asInt()).isEqualTo(4000);
        assertThat(updated.path("active").asBoolean()).isFalse();
    }

    @Test
    void professionalHoursSupportBreaks() {
        String pro = createProfessional(admin, businessId, "Carlos Lima");
        JsonNode hours = assertStatus(admin.put(base + "/professionals/" + pro + "/working-hours", Map.of("ranges", List.of(
                Map.of("dayOfWeek", 2, "start", "09:00", "end", "12:00"),
                Map.of("dayOfWeek", 2, "start", "13:00", "end", "18:00")))), 200).json();
        assertThat(hours).hasSize(2);
        assertThat(assertStatus(admin.get(base + "/professionals/" + pro + "/working-hours"), 200).json()).hasSize(2);
    }

    @Test
    void publicCatalogShowsOnlyActiveData() {
        String ana = createProfessional(admin, businessId, "Ana Pública");
        String inactivePro = createProfessional(admin, businessId, "Bia Inativa");
        assertStatus(admin.put(base + "/professionals/" + inactivePro, Map.of("name", "Bia Inativa", "active", false)), 200);
        String corte = createService(admin, businessId, "Corte público", 5000, 30);
        String oculto = createService(admin, businessId, "Serviço oculto", 5000, 30);
        assertStatus(admin.put(base + "/services/" + oculto, Map.of("name", "Serviço oculto", "priceCents", 1,
                "durationMinutes", 30, "active", false)), 200);
        assertStatus(admin.put(base + "/professionals/" + ana + "/services", Map.of("serviceIds", List.of(corte, oculto))), 200);

        String slug = assertStatus(admin.get(base), 200).json().path("slug").asText();
        JsonNode page = assertStatus(browser().get("/api/v1/public/businesses/" + slug), 200).json();

        assertThat(page.path("services")).hasSize(1);
        assertThat(page.path("services").get(0).path("name").asText()).isEqualTo("Corte público");
        assertThat(page.path("professionals")).hasSize(1);
        assertThat(page.path("professionals").get(0).path("serviceIds")).hasSize(1); // serviço inativo omitido
        assertThat(page.toString()).doesNotContain("@teste.com").doesNotContain("userId");

        // Negócio pausado some da vitrine.
        assertStatus(admin.put(base, Map.of("name", "Estúdio Catálogo", "category", "OTHER", "status", "PAUSED")), 200);
        assertThat(browser().get("/api/v1/public/businesses/" + slug).status()).isEqualTo(404);
    }

    @Test
    void publicSearchEscapesWildcardsAndPaginates() {
        String unique = "Zeta" + System.nanoTime();
        createBusiness(admin, unique + " Barbearia");
        JsonNode found = assertStatus(browser().get("/api/v1/public/businesses?q=" + unique.toLowerCase()), 200).json();
        assertThat(found.path("totalItems").asInt()).isEqualTo(1);

        // "%" e "_" são tratados como texto literal, não como curingas.
        JsonNode wildcard = assertStatus(browser().get("/api/v1/public/businesses?q=%25%25"), 200).json();
        assertThat(wildcard.path("totalItems").asInt()).isZero();

        JsonNode capped = assertStatus(browser().get("/api/v1/public/businesses?size=5000"), 200).json();
        assertThat(capped.path("size").asInt()).isEqualTo(50);
    }
}
