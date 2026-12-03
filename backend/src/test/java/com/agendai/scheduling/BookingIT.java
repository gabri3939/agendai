package com.agendai.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.SchedulingTestBase;
import com.agendai.support.WebClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class BookingIT extends SchedulingTestBase {

    @Autowired
    JdbcTemplate jdbc;

    Scenario s;
    WebClient customer;

    @BeforeEach
    void setUp() {
        s = bookableBusiness();
        customer = registeredAndLoggedIn(uniqueEmail());
    }

    @Nested
    @DisplayName("Disponibilidade e reserva")
    class Booking {

        @Test
        @DisplayName("reserva usa preço/duração do serviço e ocupa o intervalo completo")
        void bookOccupiesFullInterval() {
            assertThat(availableTimes(s, null)).contains("10:00", "10:30", "11:00");

            JsonNode a = assertStatus(book(customer, s.booking(10, 0)), 201).json();
            assertThat(a.path("status").asText()).isEqualTo("CONFIRMED");
            assertThat(a.path("priceCents").asInt()).isEqualTo(8000);
            assertThat(a.path("durationMinutes").asInt()).isEqualTo(60);
            assertThat(a.path("endsAt").asText()).contains("T11:00");
            assertThat(a.path("professional").path("name").asText()).isEqualTo("Ana Profissional");

            // 60 min às 10h ocupa 10h–11h: 10:00, 10:15, 10:30 e 10:45 somem; 09:00 e 11:00 continuam.
            assertThat(availableTimes(s, null)).doesNotContain("10:00", "10:15", "10:30", "10:45", "09:15").contains("09:00", "11:00");
        }

        @Test
        @DisplayName("primeiro profissional disponível quando professionalId é omitido")
        void firstAvailableProfessional() {
            String bia = addProfessional(s, "Bia Segunda");
            Map<String, Object> any = new HashMap<>(s.booking(10, 0));
            any.remove("professionalId");

            String first = assertStatus(book(customer, any), 201).json().path("professional").path("id").asText();
            String second = assertStatus(book(registeredAndLoggedIn(uniqueEmail()), any), 201).json()
                    .path("professional").path("id").asText();
            assertThat(List.of(first, second)).containsExactlyInAnyOrder(s.professionalId(), bia);
            assertThat(book(registeredAndLoggedIn(uniqueEmail()), any).code()).isEqualTo("SLOT_UNAVAILABLE");
        }

        @Test
        @DisplayName("horário ocupado retorna 409 com alternativas REAIS")
        void conflictReturnsRealAlternatives() {
            assertStatus(book(customer, s.booking(10, 0)), 201);
            WebClient.Response conflict = book(registeredAndLoggedIn(uniqueEmail()), s.booking(10, 30));

            assertThat(conflict.status()).isEqualTo(409);
            assertThat(conflict.code()).isEqualTo("SLOT_UNAVAILABLE");
            JsonNode alternatives = conflict.json().path("alternatives");
            assertThat(alternatives).isNotEmpty();
            List<String> available = availableTimes(s, null);
            alternatives.forEach(alt -> {
                String start = alt.path("startsAt").asText();
                if (start.startsWith(s.date().toString())) {
                    assertThat(available).contains(start.substring(11, 16));
                }
            });
        }

        @Test
        @DisplayName("recusa horários fora do expediente, desalinhados ou no passado")
        void rejectsInvalidTimes() {
            assertThat(book(customer, s.booking(6, 0)).code()).isEqualTo("SLOT_UNAVAILABLE");
            assertThat(book(customer, s.booking(19, 30)).code()).isEqualTo("SLOT_UNAVAILABLE"); // terminaria 20:30
            assertThat(book(customer, s.booking(10, 7)).code()).isEqualTo("SLOT_UNAVAILABLE");
            Map<String, Object> past = new HashMap<>(s.booking(10, 0));
            past.put("startsAt", s.date().minusDays(30).atTime(10, 0).atZone(SP).toOffsetDateTime().toString());
            assertThat(book(customer, past).code()).isEqualTo("SLOT_UNAVAILABLE");
        }

        @Test
        @DisplayName("cliente não consegue definir preço, duração ou status (mass assignment)")
        void cannotTamperWithPriceOrDuration() {
            for (String field : List.of("priceCents", "durationMinutes", "status", "customerId")) {
                Map<String, Object> body = new HashMap<>(s.booking(10, 0));
                body.put(field, field.equals("status") ? "COMPLETED" : 1);
                assertThat(book(customer, body).code()).as(field).isEqualTo("MALFORMED_REQUEST");
            }
        }

        @Test
        @DisplayName("profissional que não oferece o serviço → 404")
        void professionalMustOfferService() {
            String other = createProfessional(s.admin(), s.businessId(), "Sem Serviço");
            Map<String, Object> body = new HashMap<>(s.booking(10, 0));
            body.put("professionalId", other);
            assertThat(book(customer, body).status()).isEqualTo(404);
        }

        @Test
        @DisplayName("negócio pausado não aceita reservas")
        void pausedBusinessRejectsBookings() {
            assertStatus(s.admin().put("/api/v1/businesses/" + s.businessId(),
                    Map.of("name", "Pausado", "category", "OTHER", "status", "PAUSED")), 200);
            assertThat(book(customer, s.booking(10, 0)).status()).isEqualTo(404);
        }

        @Test
        @DisplayName("limite de reservas futuras por cliente no mesmo negócio")
        void bookingLimitPerCustomer() {
            for (int h = 8; h < 13; h++) {
                assertStatus(book(customer, s.booking(h, 0)), 201);
            }
            assertThat(book(customer, s.booking(14, 0)).code()).isEqualTo("BOOKING_LIMIT");
        }
    }

    @Nested
    @DisplayName("Idempotência")
    class Idempotency {

        @Test
        void sameKeyReplaysWithoutDuplicating() {
            Map<String, String> key = idem();
            WebClient.Response first = assertStatus(customer.post("/api/v1/appointments", s.booking(10, 0), key), 201);
            WebClient.Response again = assertStatus(customer.post("/api/v1/appointments", s.booking(10, 0), key), 201);

            assertThat(again.json().path("id").asText()).isEqualTo(first.json().path("id").asText());
            assertThat(first.header("Idempotent-Replayed")).isEqualTo("false");
            assertThat(again.header("Idempotent-Replayed")).isEqualTo("true");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM appointments WHERE business_id = ?::uuid", Integer.class,
                    s.businessId())).isEqualTo(1);
        }

        @Test
        void sameKeyWithDifferentBodyIsRejected() {
            Map<String, String> key = idem();
            assertStatus(customer.post("/api/v1/appointments", s.booking(10, 0), key), 201);
            assertThat(customer.post("/api/v1/appointments", s.booking(14, 0), key).code()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        }

        @Test
        void keyIsRequired() {
            assertThat(customer.post("/api/v1/appointments", s.booking(10, 0)).code()).isEqualTo("IDEMPOTENCY_KEY_REQUIRED");
        }

        @Test
        void failedAttemptDoesNotBurnTheKey() {
            assertStatus(book(registeredAndLoggedIn(uniqueEmail()), s.booking(10, 0)), 201);
            Map<String, String> key = idem();
            assertThat(customer.post("/api/v1/appointments", s.booking(10, 0), key).status()).isEqualTo(409);
            // Mesma chave e mesmo corpo: a falha foi desfeita, então a requisição é reavaliada (continua 409).
            assertThat(customer.post("/api/v1/appointments", s.booking(10, 0), key).status()).isEqualTo(409);
        }
    }

    @Nested
    @DisplayName("Consulta, cancelamento e remarcação")
    class Lifecycle {

        @Test
        @DisplayName("cliente vê só os próprios agendamentos; terceiros recebem 404")
        void ownershipIsEnforced() {
            String id = assertStatus(book(customer, s.booking(10, 0)), 201).json().path("id").asText();
            JsonNode mine = assertStatus(customer.get("/api/v1/me/appointments"), 200).json();
            assertThat(mine.path("items").get(0).path("id").asText()).isEqualTo(id);

            WebClient intruder = registeredAndLoggedIn(uniqueEmail());
            assertThat(intruder.get("/api/v1/appointments/" + id).status()).isEqualTo(404);
            assertThat(intruder.post("/api/v1/appointments/" + id + "/cancel", Map.of()).status()).isEqualTo(404);
            assertThat(intruder.post("/api/v1/appointments/" + id + "/reschedule", Map.of("startsAt", s.at(14, 0))).status())
                    .isEqualTo(404);
            assertThat(assertStatus(intruder.get("/api/v1/me/appointments"), 200).json().path("items")).isEmpty();
            assertThat(assertStatus(customer.get("/api/v1/appointments/" + id), 200).json().path("appointment").path("status")
                    .asText()).isEqualTo("CONFIRMED");
        }

        @Test
        @DisplayName("cancelamento libera o horário e fica no histórico")
        void cancelFreesSlotAndRecordsHistory() {
            String id = assertStatus(book(customer, s.booking(10, 0)), 201).json().path("id").asText();
            JsonNode cancelled = assertStatus(customer.post("/api/v1/appointments/" + id + "/cancel",
                    Map.of("reason", "Imprevisto")), 200).json();
            assertThat(cancelled.path("status").asText()).isEqualTo("CANCELLED");
            assertThat(availableTimes(s, null)).contains("10:00");

            JsonNode detail = assertStatus(customer.get("/api/v1/appointments/" + id), 200).json();
            List<String> actions = new ArrayList<>();
            detail.path("history").forEach(h -> actions.add(h.path("action").asText()));
            assertThat(actions).containsExactly("CREATED", "CANCELLED");

            assertThat(customer.post("/api/v1/appointments/" + id + "/cancel", Map.of()).code()).isEqualTo("NOT_CHANGEABLE");
        }

        @Test
        @DisplayName("prazo de cancelamento vale para o cliente; a equipe ainda pode cancelar")
        void cancellationDeadline() {
            assertStatus(s.admin().put("/api/v1/businesses/" + s.businessId() + "/settings", Map.of(
                    "minAdvanceMinutes", 0, "maxAdvanceDays", 60, "cancelDeadlineMinutes", 10080, "slotStepMinutes", 15)), 200);
            Map<String, Object> soon = new HashMap<>(s.booking(10, 0));
            soon.put("startsAt", s.date().minusDays(5).atTime(10, 0).atZone(SP).toOffsetDateTime().toString());
            JsonNode a = assertStatus(book(customer, soon), 201).json();
            assertThat(a.path("cancellable").asBoolean()).isFalse();

            WebClient.Response late = customer.post("/api/v1/appointments/" + a.path("id").asText() + "/cancel", Map.of());
            assertThat(late.code()).isEqualTo("CANCELLATION_DEADLINE");
            assertStatus(s.admin().post("/api/v1/appointments/" + a.path("id").asText() + "/cancel", Map.of()), 200);
        }

        @Test
        @DisplayName("remarcação move o agendamento e libera o horário antigo")
        void reschedule() {
            String id = assertStatus(book(customer, s.booking(10, 0)), 201).json().path("id").asText();
            JsonNode moved = assertStatus(customer.post("/api/v1/appointments/" + id + "/reschedule",
                    Map.of("startsAt", s.at(14, 0))), 200).json();
            assertThat(moved.path("startsAt").asText()).contains("T14:00");
            assertThat(availableTimes(s, null)).contains("10:00").doesNotContain("14:00", "14:30");

            // Remarcar para cima de outra reserva → 409.
            assertStatus(book(registeredAndLoggedIn(uniqueEmail()), s.booking(16, 0)), 201);
            assertThat(customer.post("/api/v1/appointments/" + id + "/reschedule", Map.of("startsAt", s.at(15, 30))).code())
                    .isEqualTo("SLOT_UNAVAILABLE");
        }
    }

    @Nested
    @DisplayName("Agenda da equipe e bloqueios")
    class Staff {

        @Test
        @DisplayName("bloqueio remove horários e não pode cobrir agendamentos ativos")
        void blocks() {
            String base = "/api/v1/businesses/" + s.businessId();
            JsonNode block = assertStatus(s.admin().post(base + "/professionals/" + s.professionalId() + "/blocks",
                    Map.of("startsAt", s.at(15, 0), "endsAt", s.at(17, 0), "reason", "Consulta médica")), 201).json();
            assertThat(availableTimes(s, null)).doesNotContain("14:30", "15:00", "16:45").contains("14:00", "17:00");
            assertThat(book(customer, s.booking(15, 0)).code()).isEqualTo("SLOT_UNAVAILABLE");

            assertStatus(book(customer, s.booking(10, 0)), 201);
            WebClient.Response over = s.admin().post(base + "/professionals/" + s.professionalId() + "/blocks",
                    Map.of("startsAt", s.at(9, 0), "endsAt", s.at(12, 0)));
            assertThat(over.code()).isEqualTo("BLOCK_CONFLICTS_APPOINTMENTS");

            WebClient.Response overlap = s.admin().post(base + "/professionals/" + s.professionalId() + "/blocks",
                    Map.of("startsAt", s.at(16, 0), "endsAt", s.at(18, 0)));
            assertThat(overlap.code()).isEqualTo("BLOCK_OVERLAP");

            assertStatus(s.admin().delete(base + "/blocks/" + block.path("id").asText()), 204);
            assertThat(availableTimes(s, null)).contains("15:00");
        }

        @Test
        @DisplayName("admin vê toda a agenda; profissional só a própria; cliente nada")
        void agendaVisibility() {
            String bia = addProfessional(s, "Bia Agenda");
            String proEmail = uniqueEmail();
            WebClient proWeb = registeredAndLoggedIn(proEmail);
            inviteAndAccept(s.admin(), s.businessId(), bia, proEmail, proWeb);

            assertStatus(book(customer, s.booking(10, 0)), 201); // com a Ana
            Map<String, Object> withBia = new HashMap<>(s.booking(11, 0));
            withBia.put("professionalId", bia);
            assertStatus(book(registeredAndLoggedIn(uniqueEmail()), withBia), 201);

            String range = "?from=" + s.at(0, 0).replace("+", "%2B") + "&to=" + s.date().plusDays(1).atStartOfDay(SP)
                    .toOffsetDateTime().toString().replace("+", "%2B");
            String agenda = "/api/v1/businesses/" + s.businessId() + "/agenda" + range;

            JsonNode all = assertStatus(s.admin().get(agenda), 200).json();
            assertThat(all.path("appointments")).hasSize(2);
            assertThat(all.path("appointments").get(0).path("customerName").asText()).isEqualTo("Maria Teste");

            JsonNode own = assertStatus(proWeb.get(agenda), 200).json();
            assertThat(own.path("appointments")).hasSize(1);
            assertThat(own.path("appointments").get(0).path("professional").path("id").asText()).isEqualTo(bia);
            assertThat(proWeb.get(agenda + "&professionalId=" + s.professionalId()).status()).isEqualTo(403);

            assertThat(customer.get(agenda).status()).isEqualTo(404);
        }

        @Test
        @DisplayName("resultado do atendimento só após o início e só pela equipe")
        void outcome() {
            String id = assertStatus(book(customer, s.booking(10, 0)), 201).json().path("id").asText();
            String path = "/api/v1/businesses/" + s.businessId() + "/appointments/" + id + "/outcome";
            assertThat(s.admin().post(path, Map.of("status", "COMPLETED")).code()).isEqualTo("INVALID_STATUS_TRANSITION");
            assertThat(customer.post(path, Map.of("status", "COMPLETED")).status()).isEqualTo(404);

            jdbc.update("""
                UPDATE appointments SET starts_at = starts_at - interval '30 days', ends_at = ends_at - interval '30 days',
                       occupied_until = occupied_until - interval '30 days' WHERE id = ?::uuid""", id);
            assertThat(assertStatus(s.admin().post(path, Map.of("status", "NO_SHOW")), 200).json().path("status").asText())
                    .isEqualTo("NO_SHOW");
        }
    }
}
