package com.agendai.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.PostgresIntegrationTest;
import com.agendai.support.WebClient;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class AuthFlowIT extends PostgresIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Nested
    @DisplayName("Cadastro e verificação de e-mail")
    class Registration {

        @Test
        @DisplayName("fluxo completo: cadastro → login bloqueado até verificar → verificação → login → /me")
        void fullFlow() {
            String email = uniqueEmail();
            WebClient web = browser();
            register(web, email, STRONG_PASSWORD);

            WebClient.Response early = web.post("/api/v1/auth/login", Map.of("email", email, "password", STRONG_PASSWORD));
            assertThat(early.status()).isEqualTo(403);
            assertThat(early.code()).isEqualTo("EMAIL_NOT_VERIFIED");

            String token = mail.awaitToken(email, "Confirme");
            assertStatus(web.post("/api/v1/auth/verify-email", Map.of("token", token)), 204);

            WebClient.Response login = assertStatus(
                    web.post("/api/v1/auth/login", Map.of("email", email.toUpperCase(), "password", STRONG_PASSWORD)), 200);
            assertThat(login.json().path("email").asText()).isEqualTo(email);
            assertThat(login.json().has("passwordHash")).isFalse();

            WebClient.Response me = assertStatus(web.get("/api/v1/me"), 200);
            assertThat(me.json().path("fullName").asText()).isEqualTo("Maria Teste");
        }

        @Test
        @DisplayName("token de verificação é de uso único")
        void verificationTokenSingleUse() {
            String email = uniqueEmail();
            WebClient web = browser();
            register(web, email, STRONG_PASSWORD);
            String token = mail.awaitToken(email, "Confirme");

            assertStatus(web.post("/api/v1/auth/verify-email", Map.of("token", token)), 204);
            WebClient.Response again = web.post("/api/v1/auth/verify-email", Map.of("token", token));
            assertThat(again.status()).isEqualTo(400);
            assertThat(again.code()).isEqualTo("INVALID_TOKEN");
        }

        @Test
        @DisplayName("e-mail já cadastrado recebe a MESMA resposta (sem enumeração) e não cria outra conta")
        void duplicateRegistrationIsIndistinguishable() {
            String email = uniqueEmail();
            WebClient web = browser();
            WebClient.Response first = assertStatus(web.post("/api/v1/auth/register",
                    Map.of("email", email, "password", STRONG_PASSWORD, "fullName", "Maria Teste", "acceptTerms", true)), 202);
            WebClient.Response second = assertStatus(web.post("/api/v1/auth/register",
                    Map.of("email", email.toUpperCase(), "password", "Outra-Senha-Forte-99", "fullName", "Intruso Silva", "acceptTerms", true)), 202);

            assertThat(second.body()).isEqualTo(first.body());
            assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email)).isEqualTo(1);
            // O dono legítimo é avisado da tentativa.
            assertThat(mail.awaitMail(email, "Tentativa de cadastro")).isNotNull();
        }

        @Test
        @DisplayName("rejeita campos extras (mass assignment) como status/role")
        void rejectsMassAssignment() {
            WebClient.Response res = browser().post("/api/v1/auth/register", Map.of(
                    "email", uniqueEmail(), "password", STRONG_PASSWORD, "fullName", "Maria Teste",
                    "acceptTerms", true, "status", "ACTIVE", "role", "ADMIN"));
            assertThat(res.status()).isEqualTo(400);
            assertThat(res.code()).isEqualTo("MALFORMED_REQUEST");
        }

        @Test
        @DisplayName("rejeita senhas fracas, comuns ou que contêm dados do usuário")
        void rejectsWeakPasswords() {
            WebClient web = browser();
            for (String weak : new String[] {"curta", "password123", "aaaaaaaaaaaa", "mariateste-2026"}) {
                WebClient.Response res = web.post("/api/v1/auth/register",
                        Map.of("email", "mariateste@teste.com", "password", weak, "fullName", "Maria Teste", "acceptTerms", true));
                assertThat(res.status()).as(weak).isEqualTo(400);
            }
        }

        @Test
        @DisplayName("armazena a senha com Argon2id, nunca em texto puro")
        void storesArgon2Hash() {
            String email = uniqueEmail();
            register(browser(), email, STRONG_PASSWORD);
            String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, email);
            assertThat(hash).startsWith("{argon2}$argon2id$").doesNotContain(STRONG_PASSWORD);
        }
    }

    @Nested
    @DisplayName("Login e proteção contra força bruta")
    class Login {

        @Test
        @DisplayName("senha errada e e-mail inexistente produzem a mesma resposta")
        void noUserEnumerationOnLogin() {
            String email = uniqueEmail();
            registeredAndLoggedIn(email);
            WebClient web = browser();

            WebClient.Response wrongPassword = web.post("/api/v1/auth/login", Map.of("email", email, "password", "Senha-Errada-123"));
            WebClient.Response unknownEmail = web.post("/api/v1/auth/login", Map.of("email", uniqueEmail(), "password", "Senha-Errada-123"));

            assertThat(wrongPassword.status()).isEqualTo(401);
            assertThat(unknownEmail.status()).isEqualTo(401);
            assertThat(wrongPassword.body()).isEqualTo(unknownEmail.body());
        }

        @Test
        @DisplayName("bloqueia temporariamente após falhas consecutivas, mesmo com a senha correta")
        void lockout() {
            String email = uniqueEmail();
            registeredAndLoggedIn(email);
            WebClient attacker = browser();
            for (int i = 0; i < 5; i++) {
                assertStatus(attacker.post("/api/v1/auth/login", Map.of("email", email, "password", "Tentativa-" + i + "-xyz")), 401);
            }
            WebClient.Response locked = attacker.post("/api/v1/auth/login", Map.of("email", email, "password", STRONG_PASSWORD));
            assertThat(locked.status()).isEqualTo(401);

            // Bloqueio expirado → login volta a funcionar e o contador é zerado.
            jdbc.update("UPDATE users SET locked_until = now() - interval '1 second' WHERE email = ?", email);
            assertStatus(browser().post("/api/v1/auth/login", Map.of("email", email, "password", STRONG_PASSWORD)), 200);
            assertThat(jdbc.queryForObject("SELECT failed_login_count FROM users WHERE email = ?", Integer.class, email)).isZero();
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM security_events e JOIN users u ON u.id = e.user_id WHERE u.email = ? AND e.event_type = 'ACCOUNT_LOCKED'",
                    Integer.class, email)).isEqualTo(1);
        }

        @Test
        @DisplayName("cookies de sessão são HttpOnly, Secure e SameSite=Strict; refresh restrito ao path de auth")
        void sessionCookieFlags() {
            String email = uniqueEmail();
            WebClient web = browser();
            register(web, email, STRONG_PASSWORD);
            assertStatus(web.post("/api/v1/auth/verify-email", Map.of("token", mail.awaitToken(email, "Confirme"))), 204);
            WebClient.Response login = assertStatus(web.post("/api/v1/auth/login", Map.of("email", email, "password", STRONG_PASSWORD)), 200);

            String access = login.setCookieHeaders().stream().filter(h -> h.startsWith("agendai_at=")).findFirst().orElseThrow();
            String refresh = login.setCookieHeaders().stream().filter(h -> h.startsWith("agendai_rt=")).findFirst().orElseThrow();
            assertThat(access).contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api");
            assertThat(refresh).contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/v1/auth");
            // O token nunca aparece no corpo da resposta (não pode parar em localStorage).
            assertThat(login.body()).doesNotContain(web.cookie("agendai_at"));
        }
    }

    @Nested
    @DisplayName("Sessões, refresh e logout")
    class Sessions {

        @Test
        @DisplayName("refresh rotaciona o token; reuso do token antigo revoga a sessão inteira")
        void refreshRotationAndReuseDetection() {
            WebClient web = registeredAndLoggedIn(uniqueEmail());
            String oldRefresh = web.cookie("agendai_rt");

            assertStatus(web.post("/api/v1/auth/refresh"), 204);
            String newRefresh = web.cookie("agendai_rt");
            assertThat(newRefresh).isNotEqualTo(oldRefresh);
            assertStatus(web.get("/api/v1/me"), 200);

            // Atacante reapresenta o token antigo (roubado).
            WebClient attacker = browser();
            attacker.setCookie("agendai_rt", oldRefresh);
            assertThat(attacker.post("/api/v1/auth/refresh").status()).isEqualTo(401);

            // A família foi revogada: o token novo e o access token também deixam de valer.
            assertThat(web.get("/api/v1/me").status()).isEqualTo(401);
            assertThat(web.post("/api/v1/auth/refresh").status()).isEqualTo(401);
        }

        @Test
        @DisplayName("após logout, o access token (ainda não expirado) é rejeitado")
        void accessTokenInvalidAfterLogout() {
            WebClient web = registeredAndLoggedIn(uniqueEmail());
            String stolenAccess = web.cookie("agendai_at");

            assertStatus(web.post("/api/v1/auth/logout"), 204);
            assertThat(web.cookie("agendai_at")).isNull();

            WebClient attacker = browser();
            attacker.setCookie("agendai_at", stolenAccess);
            assertThat(attacker.get("/api/v1/me").status()).isEqualTo(401);
        }

        @Test
        @DisplayName("logout-all encerra todas as sessões do usuário")
        void logoutAll() {
            String email = uniqueEmail();
            WebClient phone = registeredAndLoggedIn(email);
            WebClient laptop = browser();
            assertStatus(laptop.post("/api/v1/auth/login", Map.of("email", email, "password", STRONG_PASSWORD)), 200);

            assertStatus(laptop.post("/api/v1/auth/logout-all"), 204);
            assertThat(phone.get("/api/v1/me").status()).isEqualTo(401);
            assertThat(laptop.get("/api/v1/me").status()).isEqualTo(401);
        }

        @Test
        @DisplayName("sessão expirada pelo tempo de vida absoluto não pode ser renovada")
        void absoluteSessionLifetime() {
            String email = uniqueEmail();
            WebClient web = registeredAndLoggedIn(email);
            jdbc.update("""
                UPDATE refresh_tokens SET session_started_at = now() - interval '31 days'
                 WHERE user_id = (SELECT id FROM users WHERE email = ?)""", email);

            assertThat(web.get("/api/v1/me").status()).isEqualTo(401);
            assertThat(web.post("/api/v1/auth/refresh").status()).isEqualTo(401);
        }

        @Test
        @DisplayName("usuário só revoga as próprias sessões (id de outra pessoa → 404)")
        void cannotRevokeOtherUsersSession() {
            WebClient alice = registeredAndLoggedIn(uniqueEmail());
            WebClient bob = registeredAndLoggedIn(uniqueEmail());
            String bobSession = assertStatus(bob.get("/api/v1/me/sessions"), 200).json().get(0).path("id").asText();

            assertThat(alice.delete("/api/v1/me/sessions/" + bobSession).status()).isEqualTo(404);
            assertStatus(bob.get("/api/v1/me"), 200);

            assertStatus(bob.delete("/api/v1/me/sessions/" + bobSession), 204);
            assertThat(bob.get("/api/v1/me").status()).isEqualTo(401);
        }
    }

    @Nested
    @DisplayName("Recuperação e troca de senha")
    class PasswordRecovery {

        @Test
        @DisplayName("resposta idêntica para e-mail existente e inexistente")
        void forgotPasswordNoEnumeration() {
            String email = uniqueEmail();
            registeredAndLoggedIn(email);
            WebClient web = browser();
            WebClient.Response known = assertStatus(web.post("/api/v1/auth/forgot-password", Map.of("email", email)), 202);
            WebClient.Response unknown = assertStatus(web.post("/api/v1/auth/forgot-password", Map.of("email", uniqueEmail())), 202);
            assertThat(known.body()).isEqualTo(unknown.body());
        }

        @Test
        @DisplayName("redefinição troca a senha, encerra sessões e o token é de uso único")
        void resetPasswordFlow() {
            String email = uniqueEmail();
            WebClient oldSession = registeredAndLoggedIn(email);
            WebClient web = browser();
            assertStatus(web.post("/api/v1/auth/forgot-password", Map.of("email", email)), 202);
            String token = mail.awaitToken(email, "Redefinição");

            String newPassword = "Nova-Senha-Muito-Boa-77";
            assertStatus(web.post("/api/v1/auth/reset-password", Map.of("token", token, "newPassword", newPassword)), 204);

            assertThat(oldSession.get("/api/v1/me").status()).isEqualTo(401);
            assertThat(web.post("/api/v1/auth/login", Map.of("email", email, "password", STRONG_PASSWORD)).status()).isEqualTo(401);
            assertStatus(web.post("/api/v1/auth/login", Map.of("email", email, "password", newPassword)), 200);

            WebClient.Response reuse = web.post("/api/v1/auth/reset-password", Map.of("token", token, "newPassword", "Outra-Senha-Boa-88"));
            assertThat(reuse.status()).isEqualTo(400);
            assertThat(reuse.code()).isEqualTo("INVALID_TOKEN");
            assertThat(mail.awaitMail(email, "foi alterada")).isNotNull();
        }

        @Test
        @DisplayName("token expirado ou substituído por um pedido mais novo é recusado")
        void expiredAndSupersededTokens() {
            String email = uniqueEmail();
            registeredAndLoggedIn(email);
            WebClient web = browser();

            assertStatus(web.post("/api/v1/auth/forgot-password", Map.of("email", email)), 202);
            String first = mail.awaitToken(email, "Redefinição");
            assertStatus(web.post("/api/v1/auth/forgot-password", Map.of("email", email)), 202);
            String second = await(() -> mail.awaitToken(email, "Redefinição"), first);

            assertThat(web.post("/api/v1/auth/reset-password", Map.of("token", first, "newPassword", "Nova-Senha-Muito-Boa-77")).status())
                    .isEqualTo(400);

            jdbc.update("UPDATE password_reset_tokens SET expires_at = now() - interval '1 minute' WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            assertThat(web.post("/api/v1/auth/reset-password", Map.of("token", second, "newPassword", "Nova-Senha-Muito-Boa-77")).status())
                    .isEqualTo(400);
        }

        @Test
        @DisplayName("troca de senha exige a senha atual e encerra as OUTRAS sessões")
        void changePassword() {
            String email = uniqueEmail();
            WebClient current = registeredAndLoggedIn(email);
            WebClient other = browser();
            assertStatus(other.post("/api/v1/auth/login", Map.of("email", email, "password", STRONG_PASSWORD)), 200);

            WebClient.Response wrong = current.post("/api/v1/me/password",
                    Map.of("currentPassword", "nao-e-essa-senha", "newPassword", "Nova-Senha-Muito-Boa-77"));
            assertThat(wrong.code()).isEqualTo("INVALID_CURRENT_PASSWORD");

            assertStatus(current.post("/api/v1/me/password",
                    Map.of("currentPassword", STRONG_PASSWORD, "newPassword", "Nova-Senha-Muito-Boa-77")), 204);
            assertStatus(current.get("/api/v1/me"), 200);
            assertThat(other.get("/api/v1/me").status()).isEqualTo(401);
        }
    }

    @Nested
    @DisplayName("Perfil")
    class Profile {

        @Test
        @DisplayName("atualiza nome e telefone; não permite alterar e-mail por esse endpoint")
        void updateProfile() {
            String email = uniqueEmail();
            WebClient web = registeredAndLoggedIn(email);

            WebClient.Response ok = assertStatus(web.put("/api/v1/me", Map.of("fullName", "Maria Souza", "phone", "+5511999998888")), 200);
            assertThat(ok.json().path("fullName").asText()).isEqualTo("Maria Souza");
            assertThat(ok.json().path("phone").asText()).isEqualTo("+5511999998888");

            WebClient.Response hijack = web.put("/api/v1/me", Map.of("fullName", "Maria", "email", "outro@teste.com"));
            assertThat(hijack.status()).isEqualTo(400);
            assertThat(assertStatus(web.get("/api/v1/me"), 200).json().path("email").asText()).isEqualTo(email);
        }

        @Test
        @DisplayName("rota protegida sem login retorna 401 em JSON")
        void unauthenticated() {
            WebClient.Response res = browser().get("/api/v1/me");
            assertThat(res.status()).isEqualTo(401);
            assertThat(res.code()).isEqualTo("UNAUTHENTICATED");
        }
    }

    @Nested
    @DisplayName("CSRF")
    class Csrf {

        @Test
        @DisplayName("POST sem o header X-XSRF-TOKEN é recusado")
        void rejectsMissingCsrfHeader() {
            WebClient web = browser().withoutCsrfHeader();
            WebClient.Response res = web.post("/api/v1/auth/login", Map.of("email", uniqueEmail(), "password", STRONG_PASSWORD));
            assertThat(res.status()).isEqualTo(403);
            assertThat(res.code()).isEqualTo("CSRF_INVALID");
        }

        @Test
        @DisplayName("header com valor diferente do cookie é recusado")
        void rejectsMismatchedToken() {
            WebClient web = browser();
            web.setCookie("XSRF-TOKEN", "valor-forjado-pelo-atacante");
            WebClient.Response res = web.withoutCsrfHeader().post("/api/v1/auth/forgot-password", Map.of("email", uniqueEmail()));
            assertThat(res.status()).isEqualTo(403);
        }
    }

    /** Aguarda um token diferente de "previous" (novo e-mail). */
    private static String await(java.util.concurrent.Callable<String> supplier, String previous) {
        return org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(10))
                .until(supplier, t -> !t.equals(previous));
    }
}
