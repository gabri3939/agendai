package com.agendai.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.PostgresIntegrationTest;
import com.agendai.support.WebClient;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {
    "app.security.rate-limit.login-per-ip=5",
    "app.security.rate-limit.login-per-email=3",
    "app.security.rate-limit.password-reset-per-email=2",
})
class RateLimitIT extends PostgresIntegrationTest {

    @Test
    void loginIsLimitedPerEmailAcrossDifferentIps() {
        String victim = uniqueEmail();
        // Password spraying/credential stuffing distribuído: IPs diferentes, mesma conta.
        for (int i = 0; i < 3; i++) {
            WebClient.Response r = browser().fromIp("203.0.113." + i)
                    .post("/api/v1/auth/login", Map.of("email", victim, "password", "Tentativa-" + i + "-abc"));
            assertThat(r.status()).isEqualTo(401);
        }
        WebClient.Response blocked = browser().fromIp("203.0.113.99")
                .post("/api/v1/auth/login", Map.of("email", victim, "password", "Tentativa-x-abc"));
        assertThat(blocked.status()).isEqualTo(429);
        assertThat(blocked.code()).isEqualTo("RATE_LIMITED");
        assertThat(blocked.header("Retry-After")).isNotBlank();
    }

    @Test
    void loginIsLimitedPerIpAcrossDifferentAccounts() {
        WebClient attacker = browser().fromIp("192.0.2.77");
        for (int i = 0; i < 5; i++) {
            assertThat(attacker.post("/api/v1/auth/login", Map.of("email", uniqueEmail(), "password", "Senha-Comum-123")).status())
                    .isEqualTo(401);
        }
        assertThat(attacker.post("/api/v1/auth/login", Map.of("email", uniqueEmail(), "password", "Senha-Comum-123")).status())
                .isEqualTo(429);
        // Outro IP não é afetado.
        assertThat(browser().fromIp("192.0.2.78")
                .post("/api/v1/auth/login", Map.of("email", uniqueEmail(), "password", "Senha-Comum-123")).status())
                .isEqualTo(401);
    }

    @Test
    void passwordResetIsLimitedPerEmail() {
        String email = uniqueEmail();
        WebClient web = browser().fromIp("198.51.100.200");
        assertThat(web.post("/api/v1/auth/forgot-password", Map.of("email", email)).status()).isEqualTo(202);
        assertThat(web.post("/api/v1/auth/forgot-password", Map.of("email", email)).status()).isEqualTo(202);
        assertThat(web.post("/api/v1/auth/forgot-password", Map.of("email", email)).status()).isEqualTo(429);
    }
}
