package com.agendai.auth.session;

import com.agendai.common.error.ApiException;
import com.agendai.security.AuthProperties;
import com.agendai.security.SecureTokens;
import com.agendai.security.audit.SecurityEventService;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.security.jwt.AccessTokenService;
import com.agendai.user.User;
import com.agendai.user.UserRepository;
import com.agendai.user.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sessões baseadas em famílias de refresh tokens com ROTAÇÃO a cada uso.
 * Se um token já rotacionado for apresentado novamente, é sinal de que ele
 * foi copiado: a família inteira é revogada (o atacante e a vítima perdem a
 * sessão, e a vítima precisa autenticar de novo).
 */
@Service
public class SessionService {

    private final RefreshTokenRepository tokens;
    private final UserRepository users;
    private final AccessTokenService accessTokens;
    private final SecurityEventService events;
    private final AuthProperties props;
    private final Clock clock;

    public SessionService(RefreshTokenRepository tokens, UserRepository users, AccessTokenService accessTokens,
                          SecurityEventService events, AuthProperties props, Clock clock) {
        this.tokens = tokens;
        this.users = users;
        this.accessTokens = accessTokens;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    public record IssuedSession(UUID sessionId, String accessToken, String refreshToken, Duration refreshMaxAge) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedSession start(User user, String userAgent) {
        Instant now = clock.instant();
        return issue(user.getId(), UUID.randomUUID(), now, now, userAgent).session();
    }

    /** Renova a sessão. Não desfaz a revogação ao lançar erro (noRollbackFor). */
    @Transactional(noRollbackFor = ApiException.class)
    public IssuedSession rotate(String rawRefreshToken, String userAgent, String ip) {
        Instant now = clock.instant();
        RefreshToken current = tokens.findByTokenHashForUpdate(SecureTokens.sha256Hex(rawRefreshToken))
                .orElseThrow(SessionService::invalidSession);

        if (current.getRevokedAt() != null) {
            if (current.getReplacedBy() != null) {
                tokens.revokeFamily(current.getFamilyId(), now);
                events.record(SecurityEventType.REFRESH_TOKEN_REUSE, current.getUserId(), ip,
                        Map.of("session", current.getFamilyId().toString()));
            }
            throw invalidSession();
        }
        Instant absoluteEnd = current.getSessionStartedAt().plus(props.session().absoluteTtl());
        if (!current.getExpiresAt().isAfter(now) || !absoluteEnd.isAfter(now)) {
            current.revoke(now);
            throw invalidSession();
        }
        User user = users.findById(current.getUserId())
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElse(null);
        if (user == null) {
            tokens.revokeFamily(current.getFamilyId(), now);
            throw invalidSession();
        }

        Issued next = issue(user.getId(), current.getFamilyId(), current.getSessionStartedAt(), now, userAgent);
        current.rotateTo(next.token().getId(), now);
        return next.session();
    }

    @Transactional
    public void endByRefreshToken(String rawRefreshToken, String ip) {
        tokens.findByTokenHash(SecureTokens.sha256Hex(rawRefreshToken)).ifPresent(t -> {
            tokens.revokeFamily(t.getFamilyId(), clock.instant());
            events.record(SecurityEventType.LOGOUT, t.getUserId(), ip);
        });
    }

    @Transactional
    public void endAll(UUID userId) {
        tokens.revokeAllOfUser(userId, clock.instant());
    }

    @Transactional
    public void endAllExcept(UUID userId, UUID keepSessionId) {
        tokens.revokeAllOfUserExcept(userId, keepSessionId, clock.instant());
    }

    /** Revoga uma sessão do PRÓPRIO usuário. Retorna false se não existir ou for de outra pessoa. */
    @Transactional
    public boolean endOwnSession(UUID userId, UUID sessionId) {
        return tokens.revokeFamilyOfUser(sessionId, userId, clock.instant()) > 0;
    }

    private record Issued(RefreshToken token, IssuedSession session) {}

    private Issued issue(UUID userId, UUID family, Instant sessionStartedAt, Instant now, String userAgent) {
        Instant absoluteEnd = sessionStartedAt.plus(props.session().absoluteTtl());
        Instant expiresAt = min(now.plus(props.session().refreshTtl()), absoluteEnd);
        String raw = SecureTokens.generate();
        RefreshToken saved = tokens.save(new RefreshToken(userId, family, SecureTokens.sha256Hex(raw), expiresAt, now,
                sessionStartedAt, truncate(userAgent)));
        String access = accessTokens.issue(userId, family);
        return new Issued(saved, new IssuedSession(family, access, raw, Duration.between(now, expiresAt)));
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static String truncate(String userAgent) {
        if (userAgent == null) {
            return null;
        }
        String clean = userAgent.replaceAll("\\p{Cntrl}", "");
        return clean.length() > 255 ? clean.substring(0, 255) : clean;
    }

    static ApiException invalidSession() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_INVALID", "Sua sessão expirou. Faça login novamente.");
    }
}
