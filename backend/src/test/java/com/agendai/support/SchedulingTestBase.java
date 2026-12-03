package com.agendai.support;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Cenário "agendável": negócio aberto 08–20 todos os dias, profissional com o mesmo expediente e serviço de 60 min. */
public abstract class SchedulingTestBase extends PostgresIntegrationTest {

    protected static final ZoneId SP = ZoneId.of("America/Sao_Paulo");

    protected record Scenario(WebClient admin, String businessId, String slug, String serviceId, String professionalId,
                              LocalDate date) {

        public String at(int hour, int minute) {
            return date.atTime(LocalTime.of(hour, minute)).atZone(SP).toOffsetDateTime().toString();
        }

        public Map<String, Object> booking(int hour, int minute) {
            return Map.of("businessId", businessId, "serviceId", serviceId, "professionalId", professionalId,
                    "startsAt", at(hour, minute));
        }
    }

    protected static List<Map<String, Object>> everyDay(String start, String end) {
        List<Map<String, Object>> week = new ArrayList<>();
        for (int d = 1; d <= 7; d++) {
            week.add(Map.of("dayOfWeek", d, "start", start, "end", end));
        }
        return week;
    }

    protected Scenario bookableBusiness() {
        WebClient admin = registeredAndLoggedIn(uniqueEmail());
        String businessId = createBusiness(admin, "Agenda " + System.nanoTime());
        String base = "/api/v1/businesses/" + businessId;
        assertStatus(admin.put(base + "/working-hours", Map.of("ranges", everyDay("08:00", "20:00"))), 200);
        String pro = createProfessional(admin, businessId, "Ana Profissional");
        assertStatus(admin.put(base + "/professionals/" + pro + "/working-hours", Map.of("ranges", everyDay("08:00", "20:00"))), 200);
        String service = createService(admin, businessId, "Corte 60", 8000, 60);
        assertStatus(admin.put(base + "/professionals/" + pro + "/services", Map.of("serviceIds", List.of(service))), 200);
        String slug = assertStatus(admin.get(base), 200).json().path("slug").asText();
        return new Scenario(admin, businessId, slug, service, pro, LocalDate.now(SP).plusDays(7));
    }

    protected String addProfessional(Scenario s, String name) {
        String base = "/api/v1/businesses/" + s.businessId();
        String pro = createProfessional(s.admin(), s.businessId(), name);
        assertStatus(s.admin().put(base + "/professionals/" + pro + "/working-hours", Map.of("ranges", everyDay("08:00", "20:00"))), 200);
        assertStatus(s.admin().put(base + "/professionals/" + pro + "/services", Map.of("serviceIds", List.of(s.serviceId()))), 200);
        return pro;
    }

    protected static Map<String, String> idem() {
        return Map.of("Idempotency-Key", "k-" + UUID.randomUUID());
    }

    protected WebClient.Response book(WebClient customer, Map<String, Object> body) {
        return customer.post("/api/v1/appointments", body, idem());
    }

    protected List<String> availableTimes(Scenario s, String professionalId) {
        String url = "/api/v1/public/businesses/" + s.slug() + "/availability?serviceId=" + s.serviceId()
                + "&date=" + s.date() + (professionalId == null ? "" : "&professionalId=" + professionalId);
        List<String> times = new ArrayList<>();
        assertStatus(browser().get(url), 200).json().path("slots")
                .forEach(slot -> times.add(slot.path("startsAt").asText().substring(11, 16)));
        return times;
    }
}
