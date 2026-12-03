package com.agendai.security.jwt;

import com.agendai.security.AuthProperties;
import com.agendai.security.AuthUser;
import java.time.Clock;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/**
 * Converte um JWT já validado (assinatura, iss, aud, exp) em uma autenticação,
 * verificando no banco que:
 *  - o usuário existe e está ATIVO;
 *  - a sessão ("sid") não foi revogada (logout, troca de senha, reuso de refresh)
 *    e não ultrapassou o tempo de vida absoluto.
 * Assim, um access token deixa de valer imediatamente após logout/revogação,
 * mesmo antes de expirar.
 */
@Component
public class SessionJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private static final String SQL = """
        SELECT u.email
          FROM users u
         WHERE u.id = ?
           AND u.status = 'ACTIVE'
           AND EXISTS (SELECT 1 FROM refresh_tokens r
                        WHERE r.family_id = ?
                          AND r.user_id = u.id
                          AND r.revoked_at IS NULL
                          AND r.expires_at > ?
                          AND r.session_started_at > ?)
        """;

    private final JdbcTemplate jdbc;
    private final AuthProperties props;
    private final Clock clock;

    public SessionJwtAuthenticationConverter(JdbcTemplate jdbc, AuthProperties props, Clock clock) {
        this.jdbc = jdbc;
        this.props = props;
        this.clock = clock;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UUID userId;
        UUID sessionId;
        try {
            userId = UUID.fromString(jwt.getSubject());
            sessionId = UUID.fromString(jwt.getClaimAsString(JwtConfig.SESSION_CLAIM));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvalidBearerTokenException("Token inválido");
        }
        Instant now = clock.instant();
        Instant absoluteCutoff = now.minus(props.session().absoluteTtl());
        List<String> emails = jdbc.queryForList(SQL, String.class,
                userId, sessionId, Timestamp.from(now), Timestamp.from(absoluteCutoff));
        if (emails.isEmpty()) {
            throw new InvalidBearerTokenException("Sessão inválida ou encerrada");
        }
        return new UserAuthentication(new AuthUser(userId, emails.getFirst(), sessionId), jwt);
    }

    /** Autenticação com o principal {@link AuthUser}. */
    public static final class UserAuthentication extends AbstractAuthenticationToken {
        private final AuthUser principal;
        private final transient Jwt jwt;

        UserAuthentication(AuthUser principal, Jwt jwt) {
            super(List.of(new SimpleGrantedAuthority("ROLE_USER")));
            this.principal = principal;
            this.jwt = jwt;
            setAuthenticated(true);
        }

        @Override
        public Object getCredentials() {
            return jwt;
        }

        @Override
        public AuthUser getPrincipal() {
            return principal;
        }

        @Override
        public String getName() {
            return principal.id().toString();
        }
    }
}
