package com.agendai.user;

import com.agendai.auth.mail.AccountMailEvents;
import com.agendai.auth.session.RefreshTokenRepository;
import com.agendai.auth.session.SessionService;
import com.agendai.common.error.ApiException;
import com.agendai.security.AuthProperties;
import com.agendai.security.AuthUser;
import com.agendai.security.audit.SecurityEventService;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.security.password.PasswordPolicy;
import com.agendai.security.ratelimit.RateLimiter;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Operações do usuário sobre a PRÓPRIA conta. Toda operação recebe a
 * identidade do token ({@link AuthUser}); não há parâmetro de id de usuário
 * vindo do cliente, o que elimina IDOR por construção.
 */
@Service
public class UserService {

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final SessionService sessions;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final RateLimiter rateLimiter;
    private final SecurityEventService events;
    private final ApplicationEventPublisher publisher;
    private final JdbcTemplate jdbc;
    private final AuthProperties props;
    private final Clock clock;

    public UserService(UserRepository users, RefreshTokenRepository refreshTokens, SessionService sessions,
                       PasswordEncoder encoder, PasswordPolicy policy, RateLimiter rateLimiter,
                       SecurityEventService events, ApplicationEventPublisher publisher, JdbcTemplate jdbc,
                       AuthProperties props, Clock clock) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.sessions = sessions;
        this.encoder = encoder;
        this.policy = policy;
        this.rateLimiter = rateLimiter;
        this.events = events;
        this.publisher = publisher;
        this.jdbc = jdbc;
        this.props = props;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MeResponse me(UUID userId) {
        User user = users.findById(userId).orElseThrow(UserService::notFound);
        List<MeResponse.Membership> memberships = jdbc.query("""
                SELECT b.id, b.name, b.slug, m.role
                  FROM business_members m
                  JOIN businesses b ON b.id = m.business_id
                 WHERE m.user_id = ?
                 ORDER BY b.name""",
                (rs, i) -> new MeResponse.Membership(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getString(3), rs.getString(4)),
                userId);
        return new MeResponse(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(),
                user.getCreatedAt(), memberships);
    }

    @Transactional
    public MeResponse updateProfile(AuthUser auth, UserRequests.UpdateProfile req, String ip) {
        User user = users.findById(auth.id()).orElseThrow(UserService::notFound);
        String phone = req.phone() == null || req.phone().isBlank() ? null : req.phone().strip();
        user.updateProfile(req.fullName().strip(), phone, clock.instant());
        events.record(SecurityEventType.PROFILE_UPDATED, user.getId(), ip);
        users.flush();
        return me(user.getId());
    }

    /**
     * Troca de senha com reautenticação. Encerra as OUTRAS sessões e mantém a atual.
     */
    @Transactional
    public void changePassword(AuthUser auth, UserRequests.ChangePassword req, String ip) {
        rateLimiter.check("change-password:user:" + auth.id(), props.rateLimit().loginPerEmail());
        User user = users.findById(auth.id()).orElseThrow(UserService::notFound);
        if (!encoder.matches(req.currentPassword(), user.getPasswordHash())) {
            events.record(SecurityEventType.PASSWORD_CHANGE_FAILED, user.getId(), ip);
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CURRENT_PASSWORD", "A senha atual está incorreta.");
        }
        if (req.currentPassword().equals(req.newPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD", "A nova senha deve ser diferente da atual.");
        }
        policy.validate(req.newPassword(), user.getEmail(), user.getFullName());
        user.changePassword(encoder.encode(req.newPassword()), clock.instant());
        sessions.endAllExcept(user.getId(), auth.sessionId());
        events.record(SecurityEventType.PASSWORD_CHANGED, user.getId(), ip);
        publisher.publishEvent(new AccountMailEvents.PasswordChanged(user.getEmail(), user.getFullName()));
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> sessions(AuthUser auth) {
        Instant now = clock.instant();
        return refreshTokens.findActiveSessions(auth.id(), now, now.minus(props.session().absoluteTtl())).stream()
                .map(t -> new SessionResponse(t.getFamilyId(), t.getSessionStartedAt(), t.getCreatedAt(),
                        t.getExpiresAt(), t.getUserAgent(), t.getFamilyId().equals(auth.sessionId())))
                .toList();
    }

    /** Só revoga sessões do próprio usuário; id de outra pessoa resulta em 404 (sem revelar existência). */
    @Transactional
    public void revokeSession(AuthUser auth, UUID sessionId, String ip) {
        if (!sessions.endOwnSession(auth.id(), sessionId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Sessão não encontrada.");
        }
        events.record(SecurityEventType.SESSION_REVOKED, auth.id(), ip);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Usuário não encontrado.");
    }
}
