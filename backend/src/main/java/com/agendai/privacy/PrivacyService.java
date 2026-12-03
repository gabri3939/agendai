package com.agendai.privacy;

import com.agendai.common.error.ApiException;
import com.agendai.scheduling.Appointment;
import com.agendai.scheduling.AppointmentHistory;
import com.agendai.scheduling.AppointmentHistoryRepository;
import com.agendai.scheduling.AppointmentRepository;
import com.agendai.security.AuthProperties;
import com.agendai.security.AuthUser;
import com.agendai.security.SecureTokens;
import com.agendai.security.audit.SecurityEventService;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.security.ratelimit.RateLimiter;
import com.agendai.user.User;
import com.agendai.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Direitos do titular (LGPD, art. 18) sobre a PRÓPRIA conta: acesso aos dados
 * (exportação) e eliminação (exclusão com anonimização). A identidade vem
 * sempre do token; não existe id de usuário vindo do cliente.
 */
@Service
public class PrivacyService {

    private final UserRepository users;
    private final AppointmentRepository appointments;
    private final AppointmentHistoryRepository history;
    private final PasswordEncoder encoder;
    private final RateLimiter rateLimiter;
    private final SecurityEventService events;
    private final ApplicationEventPublisher publisher;
    private final JdbcTemplate jdbc;
    private final AuthProperties authProps;
    private final Clock clock;

    public PrivacyService(UserRepository users, AppointmentRepository appointments, AppointmentHistoryRepository history,
                          PasswordEncoder encoder, RateLimiter rateLimiter,
                          SecurityEventService events, ApplicationEventPublisher publisher, JdbcTemplate jdbc,
                          AuthProperties authProps, Clock clock) {
        this.users = users;
        this.appointments = appointments;
        this.history = history;
        this.encoder = encoder;
        this.rateLimiter = rateLimiter;
        this.events = events;
        this.publisher = publisher;
        this.jdbc = jdbc;
        this.authProps = authProps;
        this.clock = clock;
    }

    // --------------------------------------------------------------- acesso

    /** Cópia dos dados pessoais da conta em formato estruturado (art. 18, II e V). */
    @Transactional(readOnly = true)
    public Map<String, Object> export(AuthUser auth, String ip) {
        rateLimiter.check("data-export:user:" + auth.id(), 5);
        UUID id = auth.id();
        User user = users.findById(id).orElseThrow(PrivacyService::notFound);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("geradoEm", clock.instant().toString());
        out.put("observacao", "Cópia dos dados pessoais associados à sua conta no AgendAI.");

        Map<String, Object> account = new LinkedHashMap<>();
        account.put("id", user.getId());
        account.put("email", user.getEmail());
        account.put("nome", user.getFullName());
        account.put("telefone", user.getPhone());
        account.put("situacao", user.getStatus().name());
        account.put("criadaEm", user.getCreatedAt());
        account.put("termosAceitosEm", user.getTermsAcceptedAt());
        account.put("versaoDosTermos", user.getTermsVersion());
        out.put("conta", account);

        out.put("vinculosComNegocios", jdbc.queryForList("""
                SELECT b.name AS negocio, m.role AS papel, m.created_at AS desde
                  FROM business_members m JOIN businesses b ON b.id = m.business_id
                 WHERE m.user_id = ? ORDER BY b.name""", id));
        out.put("agendamentos", jdbc.queryForList("""
                SELECT b.name AS negocio, a.service_name AS servico, p.name AS profissional,
                       a.starts_at AS inicio, a.ends_at AS fim, a.price_cents AS preco_centavos,
                       a.status AS situacao, a.customer_notes AS observacoes,
                       a.cancelled_at AS cancelado_em, a.cancel_reason AS motivo_cancelamento, a.created_at AS criado_em
                  FROM appointments a
                  JOIN businesses b ON b.id = a.business_id
                  JOIN professionals p ON p.id = a.professional_id
                 WHERE a.customer_id = ? ORDER BY a.starts_at DESC""", id));
        List<Map<String, Object>> conversations = jdbc.queryForList("""
                SELECT c.id, b.name AS negocio, c.kind AS tipo, c.created_at AS criada_em
                  FROM conversations c JOIN businesses b ON b.id = c.business_id
                 WHERE c.user_id = ? ORDER BY c.created_at DESC""", id);
        for (Map<String, Object> c : conversations) {
            c.put("mensagens", jdbc.queryForList("""
                    SELECT role AS autor, content AS texto, created_at AS enviada_em
                      FROM conversation_messages
                     WHERE conversation_id = ? AND role IN ('USER', 'ASSISTANT') AND content IS NOT NULL
                     ORDER BY id""", c.get("id")));
        }
        out.put("conversasComAssistente", conversations);
        out.put("sessoes", jdbc.queryForList("""
                SELECT session_started_at AS iniciada_em, created_at AS renovada_em, expires_at AS expira_em,
                       revoked_at AS encerrada_em, user_agent AS navegador
                  FROM refresh_tokens WHERE user_id = ? ORDER BY created_at DESC LIMIT 200""", id));
        out.put("registrosDeSeguranca", jdbc.queryForList("""
                SELECT event_type AS evento, host(ip_address) AS ip, created_at AS data
                  FROM security_events WHERE user_id = ? ORDER BY created_at DESC LIMIT 500""", id));
        out.put("mensagensDeContato", jdbc.queryForList("""
                SELECT subject AS assunto, message AS mensagem, status AS situacao, created_at AS enviada_em
                  FROM contact_messages WHERE user_id = ? ORDER BY created_at DESC""", id));

        events.record(SecurityEventType.DATA_EXPORTED, id, ip);
        return out;
    }

    // ------------------------------------------------------------ eliminação

    /**
     * Exclui a conta (art. 18, VI). Em uma transação:
     *  1. confere a senha atual (reautenticação) e bloqueia se for o último ADMIN de um negócio;
     *  2. cancela os agendamentos futuros do cliente, liberando os horários;
     *  3. apaga conversas com o assistente, sessões, tokens e chaves de idempotência;
     *  4. remove vínculos com negócios e anonimiza nome, e-mail, telefone e senha.
     * Ficam, sem identificar a pessoa, os registros que o negócio e a segurança
     * precisam manter (agendamentos passados, histórico e eventos de auditoria).
     */
    @Transactional
    public void deleteAccount(AuthUser auth, PrivacyDtos.DeleteAccount req, String ip) {
        rateLimiter.check("delete-account:user:" + auth.id(), authProps.rateLimit().loginPerEmail());
        UUID id = auth.id();
        User user = users.findById(id).orElseThrow(PrivacyService::notFound);
        if (!encoder.matches(req.currentPassword(), user.getPasswordHash())) {
            events.record(SecurityEventType.PASSWORD_CHANGE_FAILED, id, ip, Map.of("operation", "delete-account"));
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CURRENT_PASSWORD", "A senha atual está incorreta.");
        }
        List<String> soleAdminOf = jdbc.queryForList("""
                SELECT b.name FROM business_members m JOIN businesses b ON b.id = m.business_id
                 WHERE m.user_id = ? AND m.role = 'ADMIN'
                   AND NOT EXISTS (SELECT 1 FROM business_members o
                                    WHERE o.business_id = m.business_id AND o.role = 'ADMIN' AND o.user_id <> m.user_id)
                 ORDER BY b.name""", String.class, id);
        if (!soleAdminOf.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "LAST_ADMIN",
                    "Você é o único administrador de " + String.join(", ", soleAdminOf)
                            + ". Convide outro administrador antes de excluir sua conta.");
        }

        Instant now = clock.instant();
        String originalEmail = user.getEmail();
        String originalName = user.getFullName();

        List<UUID> upcoming = jdbc.queryForList("""
                SELECT id FROM appointments
                 WHERE customer_id = ? AND status IN ('PENDING', 'CONFIRMED') AND starts_at > ?
                 ORDER BY starts_at""", UUID.class, id, java.sql.Timestamp.from(now));
        for (UUID appointmentId : upcoming) {
            Appointment a = appointments.findByIdForUpdate(appointmentId).orElseThrow();
            Appointment.Status from = a.getStatus();
            a.cancel(id, "Conta excluída pelo cliente", now);
            history.save(new AppointmentHistory(a, id, AppointmentHistory.Source.SYSTEM,
                    AppointmentHistory.Action.CANCELLED, from, Map.of("by", "ACCOUNT_DELETION"), now));
        }
        appointments.flush();
        jdbc.update("UPDATE appointments SET customer_notes = NULL WHERE customer_id = ? AND customer_notes IS NOT NULL", id);

        jdbc.update("DELETE FROM conversations WHERE user_id = ?", id); // mensagens e ações pendentes em cascata
        jdbc.update("DELETE FROM idempotency_keys WHERE user_id = ?", id);
        jdbc.update("DELETE FROM password_reset_tokens WHERE user_id = ?", id);
        jdbc.update("DELETE FROM email_verification_tokens WHERE user_id = ?", id);
        jdbc.update("UPDATE professionals SET user_id = NULL, updated_at = now() WHERE user_id = ?", id);
        jdbc.update("DELETE FROM business_members WHERE user_id = ?", id);
        // Sem refresh tokens, nenhuma sessão continua válida (a sessão é conferida no banco a cada requisição).
        jdbc.update("DELETE FROM refresh_tokens WHERE user_id = ?", id);

        user.anonymize(encoder.encode(SecureTokens.generate()), now);
        users.flush();
        events.record(SecurityEventType.ACCOUNT_DELETED, id, ip, Map.of("cancelledAppointments", upcoming.size()));
        publisher.publishEvent(new PrivacyMailEvents.AccountDeleted(originalEmail, originalName));
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Usuário não encontrado.");
    }
}
