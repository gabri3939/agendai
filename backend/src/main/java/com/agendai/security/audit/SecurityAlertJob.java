package com.agendai.security.audit;

import com.agendai.common.mail.MailGateway;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Detecção de comportamento suspeito a partir da trilha de auditoria.
 *
 * A cada minuto, procura padrões nos últimos 10 minutos de security_events.
 * Cada alerta vira um evento SECURITY_ALERT, um log WARN com o marcador
 * "SECURITY_ALERT" (para o coletor de logs) e um e-mail para a equipe. O
 * mesmo alerta (regra + origem) não se repete por 30 minutos.
 *
 * As regras usam apenas consultas fixas e parametrizadas.
 */
@Component
public class SecurityAlertJob {

    private static final Logger log = LoggerFactory.getLogger("security-alert");

    /** Regras: nome, limite e consulta que devolve (origem, quantidade) acima do limite. */
    record Rule(String name, String description, String sql, int threshold) {}

    static final List<Rule> RULES = List.of(
            new Rule("BRUTE_FORCE_IP", "Muitas falhas de login a partir do mesmo IP", """
                    SELECT host(ip_address) AS subject, count(*) AS total FROM security_events
                     WHERE event_type = 'LOGIN_FAILED' AND created_at > now() - interval '10 minutes' AND ip_address IS NOT NULL
                     GROUP BY ip_address HAVING count(*) >= ?""", 20),
            new Rule("PASSWORD_SPRAYING", "Várias contas diferentes com falha de login a partir do mesmo IP", """
                    SELECT host(ip_address) AS subject, count(DISTINCT user_id) AS total FROM security_events
                     WHERE event_type = 'LOGIN_FAILED' AND created_at > now() - interval '10 minutes'
                       AND ip_address IS NOT NULL AND user_id IS NOT NULL
                     GROUP BY ip_address HAVING count(DISTINCT user_id) >= ?""", 5),
            new Rule("TOKEN_REUSE", "Refresh token reutilizado (possível roubo de sessão)", """
                    SELECT user_id::text AS subject, count(*) AS total FROM security_events
                     WHERE event_type = 'REFRESH_TOKEN_REUSE' AND created_at > now() - interval '10 minutes'
                     GROUP BY user_id HAVING count(*) >= ?""", 1),
            new Rule("AUTHZ_PROBING", "Muitos acessos negados para o mesmo usuário (sondagem de ids)", """
                    SELECT user_id::text AS subject, count(*) AS total FROM security_events
                     WHERE event_type = 'ACCESS_DENIED' AND created_at > now() - interval '10 minutes' AND user_id IS NOT NULL
                     GROUP BY user_id HAVING count(*) >= ?""", 10),
            new Rule("RATE_LIMIT_ABUSE", "Limites de requisição excedidos repetidamente pelo mesmo IP", """
                    SELECT host(ip_address) AS subject, count(*) AS total FROM security_events
                     WHERE event_type = 'RATE_LIMITED' AND created_at > now() - interval '10 minutes' AND ip_address IS NOT NULL
                     GROUP BY ip_address HAVING count(*) >= ?""", 5),
            new Rule("MASS_LOCKOUT", "Muitas contas bloqueadas em pouco tempo", """
                    SELECT 'global' AS subject, count(*) AS total FROM security_events
                     WHERE event_type = 'ACCOUNT_LOCKED' AND created_at > now() - interval '10 minutes'
                    HAVING count(*) >= ?""", 5));

    public record Alert(String rule, String description, String subject, long total) {}

    private final JdbcTemplate jdbc;
    private final SecurityEventService events;
    private final MailGateway mail;
    private final String alertEmail;

    public SecurityAlertJob(JdbcTemplate jdbc, SecurityEventService events, MailGateway mail,
                            @Value("${app.security.alert-email:seguranca@agendai.local}") String alertEmail) {
        this.jdbc = jdbc;
        this.events = events;
        this.mail = mail;
        this.alertEmail = alertEmail;
    }

    @Scheduled(fixedDelayString = "${app.security.alert-scan-interval:60s}",
            initialDelayString = "${app.security.alert-initial-delay:60s}")
    public void scheduledScan() {
        try {
            scan();
        } catch (RuntimeException e) {
            log.error("Falha na varredura de alertas de segurança", e);
        }
    }

    /** Executa todas as regras e devolve os alertas novos (já registrados e enviados). */
    public List<Alert> scan() {
        List<Alert> raised = new ArrayList<>();
        for (Rule rule : RULES) {
            List<Map<String, Object>> rows = jdbc.queryForList(rule.sql(), rule.threshold());
            for (Map<String, Object> row : rows) {
                String subject = String.valueOf(row.get("subject"));
                long total = ((Number) row.get("total")).longValue();
                if (alreadyRaised(rule.name(), subject)) {
                    continue;
                }
                Alert alert = new Alert(rule.name(), rule.description(), subject, total);
                raise(alert);
                raised.add(alert);
            }
        }
        return raised;
    }

    private boolean alreadyRaised(String rule, String subject) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM security_events
                 WHERE event_type = 'SECURITY_ALERT' AND created_at > now() - interval '30 minutes'
                   AND details ->> 'rule' = ? AND details ->> 'subject' = ?""", Integer.class, rule, subject);
        return count != null && count > 0;
    }

    private void raise(Alert a) {
        events.record(SecurityEventType.SECURITY_ALERT, null, null,
                Map.of("rule", a.rule(), "subject", a.subject(), "total", a.total()));
        log.warn("SECURITY_ALERT rule={} subject={} total={} description=\"{}\"", a.rule(), a.subject(), a.total(),
                a.description());
        try {
            mail.send(alertEmail, "[AgendAI] Alerta de segurança: " + a.rule(), """
                    Alerta de segurança do AgendAI.

                    Regra: %s
                    Descrição: %s
                    Origem: %s
                    Ocorrências nos últimos 10 minutos: %d

                    Consulte security_events e siga o procedimento em docs/incident-response.md.
                    """.formatted(a.rule(), a.description(), a.subject(), a.total()));
        } catch (RuntimeException e) {
            log.error("Falha ao enviar e-mail de alerta {}", a.rule(), e);
        }
    }
}
