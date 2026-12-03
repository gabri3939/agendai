package com.agendai.security.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Trilha de auditoria de segurança. Grava em transação PRÓPRIA (REQUIRES_NEW):
 * o evento permanece registrado mesmo que a operação principal falhe, e uma
 * falha na auditoria nunca contamina a transação principal.
 * Nunca registre senhas, tokens ou outros segredos nos detalhes.
 */
@Service
public class SecurityEventService {

    private static final Logger log = LoggerFactory.getLogger("security-audit");

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final TransactionTemplate newTransaction;

    public SecurityEventService(JdbcTemplate jdbc, ObjectMapper mapper, PlatformTransactionManager txManager) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.newTransaction = new TransactionTemplate(txManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void record(SecurityEventType type, UUID userId, String ip) {
        record(type, userId, ip, Map.of());
    }

    public void record(SecurityEventType type, UUID userId, String ip, Map<String, ?> details) {
        log.info("event={} user={} ip={}", type, userId, ip);
        try {
            String json = mapper.writeValueAsString(details == null ? Map.of() : details);
            newTransaction.executeWithoutResult(status -> jdbc.update(
                    "INSERT INTO security_events (event_type, user_id, ip_address, details) VALUES (?, ?, ?::inet, ?::jsonb)",
                    type.name(), userId, sanitizeIp(ip), json));
        } catch (Exception e) {
            // A auditoria não deve derrubar a operação, mas a falha fica no log.
            log.error("Falha ao registrar evento de segurança {}", type, e);
        }
    }

    private static String sanitizeIp(String ip) {
        if (ip == null || ip.length() > 45 || !ip.matches("^[0-9a-fA-F:.]+$")) {
            return null;
        }
        return ip;
    }
}
