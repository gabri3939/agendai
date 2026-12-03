package com.agendai.auth.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.agendai.common.error.ApiException;
import com.agendai.security.AuthProperties;
import com.agendai.security.SecureTokens;
import com.agendai.security.audit.SecurityEventService;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.security.jwt.AccessTokenService;
import com.agendai.user.User;
import com.agendai.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Regras de rotação de refresh token com relógio fixo e repositórios simulados.
 * Os testes verificam o RESULTADO (sessão emitida/recusada, estado do token) e
 * o efeito de segurança (revogação da família), não só chamadas.
 */
class SessionServiceTest {

    private static final Instant NOW = Instant.parse("2030-01-10T12:00:00Z");

    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final AccessTokenService accessTokens = mock(AccessTokenService.class);
    private final SecurityEventService events = mock(SecurityEventService.class);
    private final AuthProperties props = new AuthProperties(
            new AuthProperties.Jwt("x", "iss", "aud", Duration.ofMinutes(15)),
            new AuthProperties.Session(Duration.ofDays(7), Duration.ofDays(30)),
            true,
            new AuthProperties.Tokens(Duration.ofMinutes(30), Duration.ofHours(24)),
            new AuthProperties.Lockout(5),
            new AuthProperties.RateLimit(1, 1, 1, 1, 1, 1, 1, 1));
    private final SessionService sessions = new SessionService(tokens, users, accessTokens, events, props,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID userId = UUID.randomUUID();
    private final UUID family = UUID.randomUUID();
    private User user;

    @BeforeEach
    void setUp() {
        user = new User("a@b.com", "hash", "Ana Lima", null, NOW);
        ReflectionTestUtils.setField(user, "id", userId);
        user.markEmailVerified(NOW);
        when(users.findById(userId)).thenReturn(Optional.of(user));
        when(accessTokens.issue(any(), any())).thenReturn("jwt-novo");
        when(tokens.save(any())).thenAnswer(inv -> {
            RefreshToken t = inv.getArgument(0);
            ReflectionTestUtils.setField(t, "id", UUID.randomUUID());
            return t;
        });
    }

    private RefreshToken stored(String raw, Instant started, Instant expires) {
        RefreshToken t = new RefreshToken(userId, family, SecureTokens.sha256Hex(raw), expires, started, started, "ua");
        ReflectionTestUtils.setField(t, "id", UUID.randomUUID());
        when(tokens.findByTokenHashForUpdate(SecureTokens.sha256Hex(raw))).thenReturn(Optional.of(t));
        return t;
    }

    @Test
    void validTokenRotatesToANewOneInTheSameSession() {
        RefreshToken current = stored("atual", NOW.minus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(6)));

        SessionService.IssuedSession next = sessions.rotate("atual", "ua", "1.2.3.4");

        assertThat(next.sessionId()).isEqualTo(family);
        assertThat(next.refreshToken()).isNotEqualTo("atual").matches(SecureTokens.FORMAT);
        assertThat(next.accessToken()).isEqualTo("jwt-novo");
        assertThat(current.getRevokedAt()).isEqualTo(NOW);
        assertThat(current.getReplacedBy()).isNotNull();
        verify(tokens, never()).revokeFamily(any(), any());
    }

    @Test
    void reusingAnAlreadyRotatedTokenRevokesTheWholeFamily() {
        RefreshToken old = stored("roubado", NOW.minus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(6)));
        old.rotateTo(UUID.randomUUID(), NOW.minus(Duration.ofHours(1)));

        assertThatThrownBy(() -> sessions.rotate("roubado", "ua", "6.6.6.6"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.UNAUTHORIZED));
        verify(tokens).revokeFamily(family, NOW);
        verify(events).record(eq(SecurityEventType.REFRESH_TOKEN_REUSE), eq(userId), eq("6.6.6.6"), anyMap());
    }

    @Test
    void sessionPastAbsoluteLifetimeCannotBeRenewed() {
        RefreshToken t = stored("velho", NOW.minus(Duration.ofDays(31)), NOW.plus(Duration.ofDays(1)));
        assertThatThrownBy(() -> sessions.rotate("velho", "ua", "1.2.3.4")).isInstanceOf(ApiException.class);
        assertThat(t.getRevokedAt()).isEqualTo(NOW);
    }

    @Test
    void newTokenNeverOutlivesTheAbsoluteSessionLimit() {
        stored("quase", NOW.minus(Duration.ofDays(29)), NOW.plus(Duration.ofDays(3)));
        SessionService.IssuedSession next = sessions.rotate("quase", "ua", "1.2.3.4");
        assertThat(next.refreshMaxAge()).isEqualTo(Duration.ofDays(1)); // 30 dias desde o início, não 7 a partir de agora
    }

    @Test
    void unknownTokenIsRejected() {
        when(tokens.findByTokenHashForUpdate(any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> sessions.rotate("inexistente", "ua", "1.2.3.4")).isInstanceOf(ApiException.class);
    }
}
