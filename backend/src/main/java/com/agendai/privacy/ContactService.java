package com.agendai.privacy;

import com.agendai.security.AuthUser;
import com.agendai.security.ratelimit.RateLimiter;
import com.agendai.user.EmailNormalizer;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Canal de contato (dúvidas, suporte e pedidos do titular, LGPD art. 18).
 * Limite de envio por IP e por e-mail; não guarda IP nem navegador.
 */
@Service
public class ContactService {

    private final JdbcTemplate jdbc;
    private final RateLimiter rateLimiter;
    private final ApplicationEventPublisher publisher;
    private final PrivacyProperties props;

    public ContactService(JdbcTemplate jdbc, RateLimiter rateLimiter, ApplicationEventPublisher publisher,
                          PrivacyProperties props) {
        this.jdbc = jdbc;
        this.rateLimiter = rateLimiter;
        this.publisher = publisher;
        this.props = props;
    }

    @Transactional
    public PrivacyDtos.ContactAccepted send(AuthUser user, PrivacyDtos.ContactRequest req, String ip) {
        String email = EmailNormalizer.normalize(req.email());
        rateLimiter.check("contact:ip:" + ip, props.contactPerIpMinute());
        rateLimiter.check("contact:email:" + email, props.contactPerIpMinute());
        UUID id = jdbc.queryForObject("""
                INSERT INTO contact_messages (user_id, name, email, subject, message)
                VALUES (?, ?, ?, ?, ?) RETURNING id""", UUID.class,
                user == null ? null : user.id(), req.name().strip(), email, req.subject().name(), req.message().strip());
        String protocol = id.toString().substring(0, 8).toUpperCase();
        publisher.publishEvent(new PrivacyMailEvents.ContactReceived(protocol, req.name().strip(), email,
                label(req.subject()), req.message().strip(), user != null));
        return new PrivacyDtos.ContactAccepted(protocol);
    }

    private static String label(PrivacyDtos.Subject subject) {
        return switch (subject) {
            case DUVIDA -> "Dúvida";
            case SUPORTE -> "Suporte";
            case PRIVACIDADE -> "Privacidade";
            case DIREITOS_TITULAR -> "Direitos do titular (LGPD)";
            case OUTRO -> "Outro assunto";
        };
    }
}
