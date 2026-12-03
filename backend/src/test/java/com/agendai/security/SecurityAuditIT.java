package com.agendai.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.security.audit.SecurityAlertJob;
import com.agendai.support.SchedulingTestBase;
import com.agendai.support.WebClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Auditoria (21.12): ações administrativas, falhas de autorização e abuso de
 * limites ficam registradas sem dados pessoais desnecessários, e a varredura
 * de alertas detecta os padrões suspeitos sem repetir o mesmo alerta.
 */
class SecurityAuditIT extends SchedulingTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SecurityAlertJob alerts;

    @Autowired
    private ObjectMapper json;

    private List<JsonNode> events(String type, String businessId) throws Exception {
        List<String> rows = jdbc.queryForList("""
                SELECT details::text FROM security_events
                 WHERE event_type = ? AND details ->> 'businessId' = ? ORDER BY id""", String.class, type, businessId);
        List<JsonNode> out = new java.util.ArrayList<>();
        for (String r : rows) {
            out.add(json.readTree(r));
        }
        return out;
    }

    private static String randomIp() {
        return "203.0.113." + (int) (Math.random() * 250 + 1);
    }

    @Nested
    @DisplayName("Ações administrativas")
    class AdminActions {

        @Test
        @DisplayName("mudança de preço registra quem mudou, o antes e o depois")
        void servicePriceChangeIsAudited() throws Exception {
            Scenario s = bookableBusiness();
            assertStatus(s.admin().put("/api/v1/businesses/" + s.businessId() + "/services/" + s.serviceId(),
                    Map.of("name", "Corte 60", "priceCents", 9900, "durationMinutes", 60)), 200);

            List<JsonNode> updates = events("SERVICE_UPDATED", s.businessId());
            assertThat(updates).hasSize(1);
            assertThat(updates.get(0).path("before").path("priceCents").asInt()).isEqualTo(8000);
            assertThat(updates.get(0).path("after").path("priceCents").asInt()).isEqualTo(9900);
            assertThat(events("SERVICE_CREATED", s.businessId())).hasSize(1);
            assertThat(events("BUSINESS_CREATED", s.businessId())).hasSize(1);
            assertThat(events("BUSINESS_HOURS_UPDATED", s.businessId())).hasSize(1);
        }

        @Test
        @DisplayName("convite e aceite registram a concessão de permissão, sem o e-mail convidado")
        void permissionChangesAreAudited() throws Exception {
            Scenario s = bookableBusiness();
            String email = uniqueEmail();
            WebClient pro = registeredAndLoggedIn(email);
            inviteAndAccept(s.admin(), s.businessId(), s.professionalId(), email, pro);

            assertThat(events("INVITATION_SENT", s.businessId())).singleElement()
                    .satisfies(e -> assertThat(e.path("role").asText()).isEqualTo("PROFESSIONAL"));
            assertThat(events("PERMISSION_GRANTED", s.businessId())).hasSize(1);
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM security_events WHERE details::text ILIKE ?""", Integer.class, "%" + email + "%"))
                    .isZero();
        }
    }

    @Nested
    @DisplayName("Abuso e detecção")
    class Abuse {

        @Test
        @DisplayName("acesso a negócio alheio fica registrado como ACCESS_DENIED")
        void crossTenantAccessIsAudited() {
            Scenario s = bookableBusiness();
            String email = uniqueEmail();
            WebClient intruder = registeredAndLoggedIn(email);
            UUID intruderId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);

            assertThat(intruder.get("/api/v1/businesses/" + s.businessId() + "/services").status()).isEqualTo(404);

            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM security_events
                     WHERE event_type = 'ACCESS_DENIED' AND user_id = ? AND details ->> 'reason' = 'NOT_MEMBER'""",
                    Integer.class, intruderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("sondagem de ids por um usuário gera um alerta AUTHZ_PROBING, uma única vez")
        void probingRaisesSingleAlert() {
            String email = uniqueEmail();
            WebClient intruder = registeredAndLoggedIn(email);
            UUID intruderId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
            for (int i = 0; i < 10; i++) {
                Scenario victim = i < 2 ? bookableBusiness() : null;
                String target = victim != null ? victim.businessId() : UUID.randomUUID().toString();
                // Negócios inexistentes também contam: a resposta é igual (404) e a tentativa fica registrada.
                intruder.get("/api/v1/businesses/" + target + "/services");
            }

            List<SecurityAlertJob.Alert> first = alerts.scan();
            assertThat(first).anySatisfy(a -> {
                assertThat(a.rule()).isEqualTo("AUTHZ_PROBING");
                assertThat(a.subject()).isEqualTo(intruderId.toString());
            });
            assertThat(mail.awaitMail("seguranca@agendai.local", "AUTHZ_PROBING")).isNotNull();
            assertThat(alerts.scan()).noneSatisfy(a -> assertThat(a.subject()).isEqualTo(intruderId.toString()));
        }

        @Test
        @DisplayName("força bruta a partir de um IP gera alerta BRUTE_FORCE_IP")
        void bruteForceRaisesAlert() {
            String ip = randomIp();
            WebClient attacker = browser().fromIp(ip);
            // Credential stuffing: um e-mail diferente por tentativa (o bloqueio por conta não segura isso).
            for (int i = 0; i < 20; i++) {
                attacker.post("/api/v1/auth/login", Map.of("email", uniqueEmail(), "password", "Errada-123456"));
            }
            assertThat(alerts.scan()).anySatisfy(a -> {
                assertThat(a.rule()).isEqualTo("BRUTE_FORCE_IP");
                assertThat(a.subject()).isEqualTo(ip);
                assertThat(a.total()).isGreaterThanOrEqualTo(20);
            });
        }

        @Test
        @DisplayName("limite excedido fica registrado só com a categoria, sem o e-mail da chave")
        void rateLimitIsAuditedWithoutPersonalData() {
            String ip = randomIp();
            String email = uniqueEmail();
            WebClient web = browser().fromIp(ip);
            for (int i = 0; i < 8; i++) {
                web.post("/api/v1/contact", Map.of("name", "Spam Teste", "email", email, "subject", "OUTRO",
                        "message", "Mensagem repetida número " + i));
            }
            List<String> details = jdbc.queryForList("""
                    SELECT details::text FROM security_events
                     WHERE event_type = 'RATE_LIMITED' AND host(ip_address) = ?""", String.class, ip);
            assertThat(details).hasSize(1); // uma vez por minuto, mesmo com vários bloqueios
            assertThat(details.get(0)).contains("contact").doesNotContain(email);
        }
    }
}
