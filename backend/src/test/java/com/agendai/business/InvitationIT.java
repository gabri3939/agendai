package com.agendai.business;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.PostgresIntegrationTest;
import com.agendai.support.WebClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InvitationIT extends PostgresIntegrationTest {

    WebClient admin;
    String businessId;

    @BeforeEach
    void setUp() {
        admin = registeredAndLoggedIn(uniqueEmail());
        businessId = createBusiness(admin, "Clínica Convites");
    }

    private String invitations() {
        return "/api/v1/businesses/" + businessId + "/invitations";
    }

    @Test
    void inviteResponseDoesNotRevealWhetherEmailHasAccount() {
        String existing = uniqueEmail();
        registeredAndLoggedIn(existing);
        WebClient.Response forExisting = assertStatus(admin.post(invitations(), Map.of("email", existing, "role", "PROFESSIONAL")), 202);
        WebClient.Response forUnknown = assertStatus(admin.post(invitations(), Map.of("email", uniqueEmail(), "role", "PROFESSIONAL")), 202);
        assertThat(forExisting.body()).isEqualTo(forUnknown.body());
    }

    @Test
    void onlyTheInvitedAccountCanAcceptAndOnlyOnce() {
        String proId = createProfessional(admin, businessId, "Dra. Paula");
        String invitedEmail = uniqueEmail();
        WebClient invited = registeredAndLoggedIn(invitedEmail);
        WebClient stranger = registeredAndLoggedIn(uniqueEmail());

        assertStatus(admin.post(invitations(), Map.of("email", invitedEmail, "role", "PROFESSIONAL", "professionalId", proId)), 202);
        String token = mail.awaitToken(invitedEmail, "Convite");

        // Link encaminhado para outra pessoa não funciona.
        WebClient.Response wrongAccount = stranger.post("/api/v1/invitations/accept", Map.of("token", token));
        assertThat(wrongAccount.status()).isEqualTo(400);
        assertThat(wrongAccount.code()).isEqualTo("INVALID_TOKEN");

        JsonNode accepted = assertStatus(invited.post("/api/v1/invitations/accept", Map.of("token", token)), 200).json();
        assertThat(accepted.path("role").asText()).isEqualTo("PROFESSIONAL");
        assertThat(accepted.path("professionalId").asText()).isEqualTo(proId);

        JsonNode pros = assertStatus(invited.get("/api/v1/businesses/" + businessId + "/professionals"), 200).json();
        assertThat(pros.get(0).path("isMe").asBoolean()).isTrue();

        assertThat(invited.post("/api/v1/invitations/accept", Map.of("token", token)).code()).isEqualTo("INVALID_TOKEN");
    }

    @Test
    void personWithoutAccountCanRegisterLaterAndAccept() {
        String email = uniqueEmail();
        assertStatus(admin.post(invitations(), Map.of("email", email, "role", "ADMIN")), 202);
        String token = mail.awaitToken(email, "Convite");

        WebClient newcomer = registeredAndLoggedIn(email);
        JsonNode accepted = assertStatus(newcomer.post("/api/v1/invitations/accept", Map.of("token", token)), 200).json();
        assertThat(accepted.path("role").asText()).isEqualTo("ADMIN");

        // Com dois administradores, o original pode ser removido.
        String originalId = assertStatus(admin.get("/api/v1/me"), 200).json().path("id").asText();
        assertStatus(newcomer.delete("/api/v1/businesses/" + businessId + "/members/" + originalId), 204);
        assertThat(admin.get("/api/v1/businesses/" + businessId).status()).isEqualTo(404);
    }

    @Test
    void revokedInvitationCannotBeAccepted() {
        String email = uniqueEmail();
        WebClient invited = registeredAndLoggedIn(email);
        assertStatus(admin.post(invitations(), Map.of("email", email, "role", "PROFESSIONAL")), 202);
        String token = mail.awaitToken(email, "Convite");
        String invitationId = assertStatus(admin.get(invitations()), 200).json().get(0).path("id").asText();

        assertStatus(admin.delete(invitations() + "/" + invitationId), 204);
        assertThat(invited.post("/api/v1/invitations/accept", Map.of("token", token)).status()).isEqualTo(400);
        assertThat(assertStatus(admin.get(invitations()), 200).json().get(0).path("status").asText()).isEqualTo("REVOKED");
    }

    @Test
    void professionalInviteNeverDemotesAnAdmin() {
        String email = uniqueEmail();
        WebClient second = registeredAndLoggedIn(email);
        assertStatus(admin.post(invitations(), Map.of("email", email, "role", "ADMIN")), 202);
        assertStatus(second.post("/api/v1/invitations/accept", Map.of("token", mail.awaitToken(email, "Convite"))), 200);

        assertStatus(admin.post(invitations(), Map.of("email", email, "role", "PROFESSIONAL")), 202);
        String secondToken = org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(10))
                .until(() -> mail.sentTo(email).size() >= 2 ? mail.awaitToken(email, "Convite") : null, t -> t != null);
        JsonNode accepted = assertStatus(second.post("/api/v1/invitations/accept", Map.of("token", secondToken)), 200).json();
        assertThat(accepted.path("role").asText()).isEqualTo("ADMIN");
    }

    @Test
    void cannotLinkInvitationToProfessionalOfAnotherRole() {
        String proId = createProfessional(admin, businessId, "Perfil");
        WebClient.Response res = admin.post(invitations(), Map.of("email", uniqueEmail(), "role", "ADMIN", "professionalId", proId));
        assertThat(res.status()).isEqualTo(400);
    }
}
