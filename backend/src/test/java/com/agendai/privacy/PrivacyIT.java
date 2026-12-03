package com.agendai.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.SchedulingTestBase;
import com.agendai.support.WebClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Direitos do titular (LGPD) e canal de contato: o comportamento real e as
 * tentativas de abuso (sem login, sem senha, dados de terceiros, spam).
 */
class PrivacyIT extends SchedulingTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    private static String randomIp() {
        return "10.9." + (int) (Math.random() * 250) + "." + (int) (Math.random() * 250);
    }

    @Nested
    @DisplayName("Aceite dos termos no cadastro")
    class Terms {

        @Test
        @DisplayName("cadastro sem aceitar os termos é recusado")
        void registrationRequiresAcceptance() {
            String email = uniqueEmail();
            WebClient.Response res = browser().post("/api/v1/auth/register",
                    Map.of("email", email, "password", STRONG_PASSWORD, "fullName", "Maria Teste", "acceptTerms", false));
            assertThat(res.status()).isEqualTo(400);
            WebClient.Response missing = browser().post("/api/v1/auth/register",
                    Map.of("email", email, "password", STRONG_PASSWORD, "fullName", "Maria Teste"));
            assertThat(missing.status()).isEqualTo(400);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email)).isZero();
        }

        @Test
        @DisplayName("data e versão do aceite ficam registradas")
        void acceptanceIsRecorded() {
            String email = uniqueEmail();
            registeredAndLoggedIn(email);
            Map<String, Object> row = jdbc.queryForMap("SELECT terms_version, terms_accepted_at FROM users WHERE email = ?", email);
            assertThat(row.get("terms_version")).isEqualTo(LegalDocuments.VERSION);
            assertThat(row.get("terms_accepted_at")).isNotNull();
        }
    }

    @Nested
    @DisplayName("Acesso aos dados (exportação)")
    class Export {

        @Test
        @DisplayName("exige autenticação")
        void requiresAuthentication() {
            assertThat(browser().get("/api/v1/me/data-export").status()).isEqualTo(401);
        }

        @Test
        @DisplayName("traz os dados da própria conta e nada de outras pessoas")
        void exportsOnlyOwnData() {
            Scenario s = bookableBusiness();
            String email = uniqueEmail();
            WebClient customer = registeredAndLoggedIn(email);
            WebClient other = registeredAndLoggedIn(uniqueEmail());
            assertStatus(book(customer, withNotes(s.booking(9, 0), "Prefiro máquina 2")), 201);
            assertStatus(book(other, withNotes(s.booking(11, 0), "Observação de outra pessoa")), 201);

            WebClient.Response res = assertStatus(customer.get("/api/v1/me/data-export"), 200);
            assertThat(res.header("Content-Disposition")).contains("attachment");
            assertThat(res.header("Cache-Control")).contains("no-store");
            JsonNode data = res.json();
            assertThat(data.path("conta").path("email").asText()).isEqualTo(email);
            assertThat(data.path("conta").path("versaoDosTermos").asText()).isEqualTo(LegalDocuments.VERSION);
            assertThat(data.path("agendamentos")).hasSize(1);
            assertThat(data.path("agendamentos").get(0).path("observacoes").asText()).isEqualTo("Prefiro máquina 2");
            assertThat(data.path("registrosDeSeguranca").size()).isPositive();
            assertThat(res.body()).doesNotContain("Observação de outra pessoa").doesNotContain("password");
        }
    }

    @Nested
    @DisplayName("Exclusão da conta")
    class Deletion {

        @Test
        @DisplayName("exige a senha atual e a confirmação digitada")
        void requiresReauthentication() {
            String email = uniqueEmail();
            WebClient web = registeredAndLoggedIn(email);
            WebClient.Response wrong = web.post("/api/v1/me/delete-account",
                    Map.of("currentPassword", "Senha-Errada-123", "confirmation", "EXCLUIR"));
            assertThat(wrong.status()).isEqualTo(400);
            assertThat(wrong.code()).isEqualTo("INVALID_CURRENT_PASSWORD");
            WebClient.Response noConfirm = web.post("/api/v1/me/delete-account",
                    Map.of("currentPassword", STRONG_PASSWORD, "confirmation", "sim"));
            assertThat(noConfirm.status()).isEqualTo(400);
            assertThat(assertStatus(web.get("/api/v1/me"), 200).json().path("email").asText()).isEqualTo(email);
        }

        @Test
        @DisplayName("único administrador de um negócio não pode sair sem deixar outro administrador")
        void lastAdminIsBlocked() {
            Scenario s = bookableBusiness();
            WebClient.Response res = s.admin().post("/api/v1/me/delete-account",
                    Map.of("currentPassword", STRONG_PASSWORD, "confirmation", "EXCLUIR"));
            assertThat(res.status()).isEqualTo(409);
            assertThat(res.code()).isEqualTo("LAST_ADMIN");
            assertStatus(s.admin().get("/api/v1/me"), 200);
        }

        @Test
        @DisplayName("anonimiza a conta, encerra sessões, cancela reservas futuras e apaga conversas")
        void deletesAndAnonymizes() {
            Scenario s = bookableBusiness();
            String email = uniqueEmail();
            WebClient customer = registeredAndLoggedIn(email);
            UUID userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
            String appointmentId = assertStatus(book(customer, withNotes(s.booking(10, 0), "Alergia a talco")), 201)
                    .json().path("id").asText();
            assertThat(availableTimes(s, null)).doesNotContain("10:00");
            assertStatus(customer.post("/api/v1/assistant/conversations",
                    Map.of("businessId", s.businessId(), "kind", "CUSTOMER")), 201);

            WebClient.Response res = assertStatus(customer.post("/api/v1/me/delete-account",
                    Map.of("currentPassword", STRONG_PASSWORD, "confirmation", "EXCLUIR")), 204);
            assertThat(String.join(";", res.setCookieHeaders())).contains("Max-Age=0");

            // Sessão encerrada e login com o e-mail antigo impossível.
            assertThat(customer.get("/api/v1/me").status()).isEqualTo(401);
            assertThat(browser().post("/api/v1/auth/login", Map.of("email", email, "password", STRONG_PASSWORD)).status())
                    .isEqualTo(401);

            Map<String, Object> user = jdbc.queryForMap(
                    "SELECT email, full_name, phone, status, deleted_at FROM users WHERE id = ?", userId);
            assertThat(user.get("email").toString()).startsWith("excluido-").endsWith("@agendai.invalid");
            assertThat(user.get("full_name")).isEqualTo("Conta excluída");
            assertThat(user.get("phone")).isNull();
            assertThat(user.get("status")).isEqualTo("DELETED");
            assertThat(user.get("deleted_at")).isNotNull();

            // Reserva futura cancelada, horário liberado, observação removida, histórico registrado.
            Map<String, Object> appt = jdbc.queryForMap(
                    "SELECT status, customer_notes FROM appointments WHERE id = ?::uuid", appointmentId);
            assertThat(appt.get("status")).isEqualTo("CANCELLED");
            assertThat(appt.get("customer_notes")).isNull();
            assertThat(availableTimes(s, null)).contains("10:00");
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM appointment_history
                     WHERE appointment_id = ?::uuid AND action = 'CANCELLED' AND actor_source = 'SYSTEM'""",
                    Integer.class, appointmentId)).isEqualTo(1);

            assertThat(jdbc.queryForObject("SELECT count(*) FROM conversations WHERE user_id = ?", Integer.class, userId)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE user_id = ?", Integer.class, userId)).isZero();
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM security_events WHERE user_id = ? AND event_type = 'ACCOUNT_DELETED'""",
                    Integer.class, userId)).isEqualTo(1);
            assertThat(mail.awaitMail(email, "foi excluída")).isNotNull();
        }

        @Test
        @DisplayName("um profissional vinculado perde o acesso, e o cadastro do profissional continua com o negócio")
        void professionalIsUnlinked() {
            Scenario s = bookableBusiness();
            String email = uniqueEmail();
            WebClient pro = registeredAndLoggedIn(email);
            inviteAndAccept(s.admin(), s.businessId(), s.professionalId(), email, pro);
            UUID userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);

            assertStatus(pro.post("/api/v1/me/delete-account",
                    Map.of("currentPassword", STRONG_PASSWORD, "confirmation", "EXCLUIR")), 204);

            assertThat(jdbc.queryForObject("SELECT count(*) FROM business_members WHERE user_id = ?", Integer.class, userId)).isZero();
            assertThat(jdbc.queryForObject("SELECT user_id FROM professionals WHERE id = ?::uuid", UUID.class,
                    s.professionalId())).isNull();
        }
    }

    @Nested
    @DisplayName("Canal de contato")
    class Contact {

        private Map<String, Object> message(String email) {
            return Map.of("name", "Joana Souza", "email", email, "subject", "DIREITOS_TITULAR",
                    "message", "Quero saber quais dados vocês têm sobre mim.\nObrigada.");
        }

        @Test
        @DisplayName("visitante envia mensagem; ela é guardada e encaminhada só para a caixa do AgendAI")
        void anonymousMessageIsStoredAndForwarded() {
            String email = uniqueEmail();
            JsonNode body = assertStatus(browser().fromIp(randomIp()).post("/api/v1/contact", message(email)), 202).json();
            assertThat(body.path("protocol").asText()).matches("[0-9A-F]{8}");
            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT user_id, subject, status FROM contact_messages WHERE email = ?", email);
            assertThat(row.get("user_id")).isNull();
            assertThat(row.get("subject")).isEqualTo("DIREITOS_TITULAR");
            assertThat(row.get("status")).isEqualTo("OPEN");
            assertThat(mail.awaitMail("contato@agendai.local", body.path("protocol").asText()).body()).contains(email);
            assertThat(mail.sentTo(email)).isEmpty();
        }

        @Test
        @DisplayName("mensagem de usuário logado fica associada à conta")
        void authenticatedMessageIsLinked() {
            String email = uniqueEmail();
            WebClient web = registeredAndLoggedIn(email).fromIp(randomIp());
            assertStatus(web.post("/api/v1/contact", message(email)), 202);
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM contact_messages c JOIN users u ON u.id = c.user_id WHERE u.email = ?""",
                    Integer.class, email)).isEqualTo(1);
        }

        @Test
        @DisplayName("exige CSRF, rejeita campos extras e assunto inválido")
        void rejectsForgedOrMalformedRequests() {
            String email = uniqueEmail();
            assertThat(browser().fromIp(randomIp()).withoutCsrfHeader().post("/api/v1/contact", message(email)).status())
                    .isEqualTo(403);
            Map<String, Object> extra = new HashMap<>(message(email));
            extra.put("status", "ANSWERED");
            assertThat(browser().fromIp(randomIp()).post("/api/v1/contact", extra).status()).isEqualTo(400);
            Map<String, Object> badSubject = new HashMap<>(message(email));
            badSubject.put("subject", "ADMIN");
            assertThat(browser().fromIp(randomIp()).post("/api/v1/contact", badSubject).status()).isEqualTo(400);
            Map<String, Object> control = new HashMap<>(message(email));
            control.put("message", "Mensagem com caractere de controle \u0007 no meio");
            assertThat(browser().fromIp(randomIp()).post("/api/v1/contact", control).status()).isEqualTo(400);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM contact_messages WHERE email = ?", Integer.class, email)).isZero();
        }

        @Test
        @DisplayName("limita envios em sequência (spam)")
        void isRateLimited() {
            WebClient web = browser().fromIp(randomIp());
            int last = 0;
            for (int i = 0; i < 6; i++) {
                last = web.post("/api/v1/contact", message(uniqueEmail())).status();
            }
            assertThat(last).isEqualTo(429);
        }
    }

    private static Map<String, Object> withNotes(Map<String, Object> booking, String notes) {
        Map<String, Object> copy = new HashMap<>(booking);
        copy.put("notes", notes);
        return copy;
    }
}
