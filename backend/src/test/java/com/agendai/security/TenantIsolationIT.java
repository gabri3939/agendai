package com.agendai.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.PostgresIntegrationTest;
import com.agendai.support.WebClient;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Matriz de autorização entre negócios e papéis (OWASP API1 BOLA, API5 BFLA).
 *
 * Cenário: negócio A (admin A, profissional "pro" vinculado a proA1, outro
 * profissional proA2) e negócio B (admin B). Um cliente sem vínculo algum.
 */
class TenantIsolationIT extends PostgresIntegrationTest {

    WebClient adminA;
    WebClient adminB;
    WebClient pro;
    WebClient client;
    String bizA;
    String bizB;
    String serviceA;
    String serviceB;
    String proA1;
    String proA2;
    String proB;

    @BeforeEach
    void scenario() {
        adminA = registeredAndLoggedIn(uniqueEmail());
        adminB = registeredAndLoggedIn(uniqueEmail());
        String proEmail = uniqueEmail();
        pro = registeredAndLoggedIn(proEmail);
        client = registeredAndLoggedIn(uniqueEmail());

        bizA = createBusiness(adminA, "Negócio A");
        bizB = createBusiness(adminB, "Negócio B");
        serviceA = createService(adminA, bizA, "Corte A", 5000, 30);
        serviceB = createService(adminB, bizB, "Corte B", 5000, 30);
        proA1 = createProfessional(adminA, bizA, "Pro Um");
        proA2 = createProfessional(adminA, bizA, "Pro Dois");
        proB = createProfessional(adminB, bizB, "Pro B");
        inviteAndAccept(adminA, bizA, proA1, proEmail, pro);
    }

    private String a(String path) {
        return "/api/v1/businesses/" + bizA + path;
    }

    @Nested
    @DisplayName("Usuários sem vínculo recebem 404 (a existência do negócio não é revelada)")
    class Outsiders {

        @Test
        void clientCannotSeeOrChangeManagementData() {
            for (String path : List.of("", "/settings", "/working-hours", "/services", "/professionals", "/members", "/invitations")) {
                assertThat(client.get(a(path)).status()).as("GET %s", path).isEqualTo(404);
            }
            assertThat(client.put(a(""), Map.of("name", "Sequestrado", "category", "OTHER")).status()).isEqualTo(404);
            assertThat(client.post(a("/services"), Map.of("name", "Xis", "priceCents", 1, "durationMinutes", 30)).status()).isEqualTo(404);
            assertThat(client.post(a("/invitations"), Map.of("email", uniqueEmail(), "role", "ADMIN")).status()).isEqualTo(404);
        }

        @Test
        void adminOfAnotherBusinessIsAnOutsider() {
            assertThat(adminB.get(a("")).status()).isEqualTo(404);
            assertThat(adminB.get(a("/services")).status()).isEqualTo(404);
            assertThat(adminB.put(a("/services/" + serviceA),
                    Map.of("name", "Hack", "priceCents", 1, "durationMinutes", 30)).status()).isEqualTo(404);
            assertThat(adminB.put(a("/settings"), Map.of("minAdvanceMinutes", 0, "maxAdvanceDays", 1,
                    "cancelDeadlineMinutes", 0, "slotStepMinutes", 5)).status()).isEqualTo(404);
        }

        @Test
        void unknownBusinessIdAndForeignBusinessIdLookTheSame() {
            WebClient.Response foreign = client.get(a(""));
            WebClient.Response nonexistent = client.get("/api/v1/businesses/" + java.util.UUID.randomUUID());
            assertThat(foreign.status()).isEqualTo(nonexistent.status()).isEqualTo(404);
            // Mesmo código e mensagem; só o campo "instance" (caminho pedido) difere.
            assertThat(foreign.code()).isEqualTo(nonexistent.code());
            assertThat(foreign.json().path("detail")).isEqualTo(nonexistent.json().path("detail"));
        }
    }

    @Nested
    @DisplayName("BOLA: ids de outro negócio não funcionam no caminho do meu negócio")
    class CrossTenantIds {

        @Test
        void foreignServiceOrProfessionalIdsAreNotFound() {
            assertThat(adminA.put(a("/services/" + serviceB),
                    Map.of("name", "Hack", "priceCents", 1, "durationMinutes", 30)).status()).isEqualTo(404);
            assertThat(adminA.put(a("/professionals/" + proB), Map.of("name", "Hack")).status()).isEqualTo(404);
            assertThat(adminA.get(a("/professionals/" + proB + "/working-hours")).status()).isEqualTo(404);
            assertThat(adminA.put(a("/professionals/" + proA1 + "/services"), Map.of("serviceIds", List.of(serviceB))).status())
                    .isEqualTo(404);
            assertThat(adminA.post(a("/services"), Map.of("name", "Combo", "priceCents", 1, "durationMinutes", 30,
                    "professionalIds", List.of(proB))).status()).isEqualTo(404);
            assertThat(adminA.post(a("/invitations"), Map.of("email", uniqueEmail(), "role", "PROFESSIONAL",
                    "professionalId", proB)).status()).isEqualTo(404);

            // B não foi alterado.
            assertThat(assertStatus(adminB.get("/api/v1/businesses/" + bizB + "/services"), 200).json().get(0)
                    .path("name").asText()).isEqualTo("Corte B");
        }

        @Test
        void bodyCannotRedirectToAnotherBusiness() {
            WebClient.Response res = adminA.post(a("/services"), Map.of("name", "Infiltrado", "priceCents", 1,
                    "durationMinutes", 30, "businessId", bizB));
            assertThat(res.status()).isEqualTo(400);
            assertThat(res.code()).isEqualTo("MALFORMED_REQUEST");
        }
    }

    @Nested
    @DisplayName("BFLA: profissional não executa funções de administrador")
    class ProfessionalRole {

        @Test
        void canReadButNotManageTheBusiness() {
            assertThat(pro.get(a("/services")).status()).isEqualTo(200);
            assertThat(pro.get(a("/professionals")).status()).isEqualTo(200);

            assertThat(pro.post(a("/services"), Map.of("name", "Xis", "priceCents", 1, "durationMinutes", 30)).status()).isEqualTo(403);
            assertThat(pro.put(a("/services/" + serviceA), Map.of("name", "Corte A", "priceCents", 1, "durationMinutes", 30)).status())
                    .isEqualTo(403);
            assertThat(pro.put(a("/settings"), Map.of("minAdvanceMinutes", 0, "maxAdvanceDays", 1,
                    "cancelDeadlineMinutes", 0, "slotStepMinutes", 5)).status()).isEqualTo(403);
            assertThat(pro.put(a(""), Map.of("name", "Tomado", "category", "OTHER")).status()).isEqualTo(403);
            assertThat(pro.get(a("/members")).status()).isEqualTo(403);
            assertThat(pro.post(a("/invitations"), Map.of("email", uniqueEmail(), "role", "ADMIN")).status()).isEqualTo(403);
            assertThat(pro.post(a("/professionals"), Map.of("name", "Fantasma")).status()).isEqualTo(403);
        }

        @Test
        void managesOwnProfileHoursAndServicesOnly() {
            assertStatus(pro.put(a("/professionals/" + proA1), Map.of("name", "Pro Um", "bio", "Especialista em degradê")), 200);
            assertStatus(pro.put(a("/professionals/" + proA1 + "/working-hours"),
                    Map.of("ranges", List.of(Map.of("dayOfWeek", 1, "start", "09:00", "end", "17:00")))), 200);
            assertStatus(pro.put(a("/professionals/" + proA1 + "/services"), Map.of("serviceIds", List.of(serviceA))), 200);

            // Outro profissional do mesmo negócio: proibido.
            assertThat(pro.put(a("/professionals/" + proA2), Map.of("name", "Pro Dois", "bio", "alterado")).status()).isEqualTo(403);
            assertThat(pro.put(a("/professionals/" + proA2 + "/working-hours"),
                    Map.of("ranges", List.of(Map.of("dayOfWeek", 1, "start", "09:00", "end", "10:00")))).status()).isEqualTo(403);
            assertThat(pro.put(a("/professionals/" + proA2 + "/services"), Map.of("serviceIds", List.of())).status()).isEqualTo(403);

            // Disponibilidade (ativo/inativo) é decisão do administrador.
            assertThat(pro.put(a("/professionals/" + proA1), Map.of("name", "Pro Um", "active", false)).status()).isEqualTo(403);
        }

        @Test
        void removedMemberLosesAccessImmediately() {
            String proUserId = assertStatus(pro.get("/api/v1/me"), 200).json().path("id").asText();
            assertStatus(adminA.delete(a("/members/" + proUserId)), 204);

            assertThat(pro.get(a("/services")).status()).isEqualTo(404);
            assertThat(assertStatus(adminA.get(a("/professionals")), 200).json().toString())
                    .doesNotContain("\"isMe\":true");
            boolean anyLinked = false;
            for (var p : assertStatus(adminA.get(a("/professionals")), 200).json()) {
                if (p.path("id").asText().equals(proA1)) {
                    anyLinked = p.path("hasAccount").asBoolean();
                }
            }
            assertThat(anyLinked).isFalse();
        }
    }
}
