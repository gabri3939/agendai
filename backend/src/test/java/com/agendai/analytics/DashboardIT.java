package com.agendai.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.SchedulingTestBase;
import com.agendai.support.WebClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DashboardIT extends SchedulingTestBase {

    @Test
    void computesIndicatorsFromRealData() {
        Scenario s = bookableBusiness();
        WebClient a = registeredAndLoggedIn(uniqueEmail());
        WebClient b = registeredAndLoggedIn(uniqueEmail());
        WebClient c = registeredAndLoggedIn(uniqueEmail());
        assertStatus(book(a, s.booking(9, 0)), 201);
        assertStatus(book(b, s.booking(10, 0)), 201);
        String cancelled = assertStatus(book(c, s.booking(14, 0)), 201).json().path("id").asText();
        assertStatus(s.admin().post("/api/v1/appointments/" + cancelled + "/cancel", Map.of()), 200);

        String url = "/api/v1/businesses/" + s.businessId() + "/dashboard?from=" + s.date() + "&to=" + s.date();
        JsonNode d = assertStatus(s.admin().get(url), 200).json();

        assertThat(d.path("summary").path("total").asInt()).isEqualTo(3);
        assertThat(d.path("summary").path("active").asInt()).isEqualTo(2);
        assertThat(d.path("summary").path("cancelled").asInt()).isEqualTo(1);
        assertThat(d.path("summary").path("revenueCents").asLong()).isEqualTo(16000);
        assertThat(d.path("summary").path("cancellationRate").asDouble()).isEqualTo(0.333);
        assertThat(d.path("previous").path("insufficientData").asBoolean()).isTrue();

        // Expediente 08–20 (12 h = 720 min) de 1 profissional; 2 atendimentos de 60 min ativos.
        assertThat(d.path("occupancy").path("availableMinutes").asLong()).isEqualTo(720);
        assertThat(d.path("occupancy").path("bookedMinutes").asLong()).isEqualTo(120);
        assertThat(d.path("occupancy").path("rate").asDouble()).isEqualTo(0.167);

        assertThat(d.path("topServices").get(0).path("service").asText()).isEqualTo("Corte 60");
        assertThat(d.path("topServices").get(0).path("bookings").asInt()).isEqualTo(2);
        assertThat(d.path("byWeekday")).hasSize(7);
        assertThat(d.path("byHour").get(0).path("key").asInt()).isEqualTo(9);
        assertThat(d.path("byHour").get(0).path("bookings").asInt()).isEqualTo(1);
        assertThat(d.path("daily")).hasSize(1);
        assertThat(d.path("daily").get(0).path("cancelled").asInt()).isEqualTo(1);
    }

    @Test
    void defaultsToLast30DaysAndValidatesRange() {
        Scenario s = bookableBusiness();
        String base = "/api/v1/businesses/" + s.businessId() + "/dashboard";
        JsonNode d = assertStatus(s.admin().get(base), 200).json();
        assertThat(d.path("daily")).hasSize(30);
        assertThat(d.path("summary").path("insufficientData").asBoolean()).isTrue();

        assertThat(s.admin().get(base + "?from=2024-01-01&to=2026-01-01").code()).isEqualTo("INVALID_RANGE");
        assertThat(s.admin().get(base + "?from=2026-02-01&to=2026-01-01").code()).isEqualTo("INVALID_RANGE");
    }

    @Test
    void onlyAdminsSeeTheDashboard() {
        Scenario s = bookableBusiness();
        String url = "/api/v1/businesses/" + s.businessId() + "/dashboard";
        assertThat(registeredAndLoggedIn(uniqueEmail()).get(url).status()).isEqualTo(404);

        String proEmail = uniqueEmail();
        WebClient pro = registeredAndLoggedIn(proEmail);
        inviteAndAccept(s.admin(), s.businessId(), s.professionalId(), proEmail, pro);
        assertThat(pro.get(url).status()).isEqualTo(403);
    }
}
