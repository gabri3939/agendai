package com.agendai.ai.conversation;

import com.agendai.security.SecureTokens;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Ações propostas pela IA, aguardando confirmação explícita do cliente.
 * O payload canônico é gravado com seu hash SHA-256: na confirmação, o
 * servidor executa EXATAMENTE o que foi mostrado ao cliente.
 */
@Repository
public class PendingActionStore {

    public enum Type { CREATE_APPOINTMENT, CANCEL_APPOINTMENT }

    public enum Status { PENDING, EXECUTED, EXPIRED, REJECTED, FAILED }

    public record PendingAction(UUID id, UUID conversationId, UUID userId, UUID businessId, Type type, JsonNode payload,
                                String payloadHash, Status status, Instant expiresAt, UUID appointmentId) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public PendingActionStore(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /**
     * Cria uma nova proposta e EXPIRA as anteriores ainda pendentes na conversa:
     * se o cliente mudar horário, serviço ou profissional, só a proposta mais
     * recente (revalidada) pode ser confirmada.
     */
    public PendingAction create(UUID conversationId, UUID userId, UUID businessId, Type type, JsonNode payload, Instant expiresAt) {
        jdbc.update("UPDATE ai_pending_actions SET status = 'EXPIRED', resolved_at = now() WHERE conversation_id = ? AND status = 'PENDING'",
                conversationId);
        String canonical = canonical(payload);
        String hash = SecureTokens.sha256Hex(canonical);
        UUID id = jdbc.queryForObject("""
                INSERT INTO ai_pending_actions (conversation_id, user_id, business_id, action_type, payload, payload_hash, expires_at)
                VALUES (?, ?, ?, ?, ?::jsonb, ?, ?) RETURNING id""",
                UUID.class, conversationId, userId, businessId, type.name(), canonical, hash, Timestamp.from(expiresAt));
        return new PendingAction(id, conversationId, userId, businessId, type, payload, hash, Status.PENDING, expiresAt, null);
    }

    /** Busca restrita ao dono E à conversa, com trava de linha (dupla confirmação simultânea). */
    public Optional<PendingAction> findForUpdate(UUID actionId, UUID conversationId, UUID userId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM ai_pending_actions WHERE id = ? AND conversation_id = ? AND user_id = ? FOR UPDATE",
                rowMapper(), actionId, conversationId, userId).stream().findFirst();
    }

    public List<PendingAction> pendingOf(UUID conversationId) {
        jdbc.update("UPDATE ai_pending_actions SET status = 'EXPIRED', resolved_at = now() WHERE conversation_id = ? AND status = 'PENDING' AND expires_at < now()",
                conversationId);
        return jdbc.query("SELECT " + COLUMNS + " FROM ai_pending_actions WHERE conversation_id = ? AND status = 'PENDING' ORDER BY created_at",
                rowMapper(), conversationId);
    }

    /** Marca como executada de forma atômica. @return true apenas para quem efetivamente marcou. */
    public boolean markExecuted(UUID actionId, UUID appointmentId) {
        return jdbc.update("""
                UPDATE ai_pending_actions SET status = 'EXECUTED', resolved_at = now(), appointment_id = ?
                 WHERE id = ? AND status <> 'EXECUTED'""", appointmentId, actionId) == 1;
    }

    public void resolve(UUID actionId, Status status, UUID appointmentId) {
        jdbc.update("UPDATE ai_pending_actions SET status = ?, resolved_at = now(), appointment_id = COALESCE(?, appointment_id) WHERE id = ?",
                status.name(), appointmentId, actionId);
    }

    /** O payload gravado ainda corresponde ao hash? (integridade; defesa em profundidade) */
    public boolean intact(PendingAction action) {
        return SecureTokens.sha256Hex(canonical(action.payload())).equals(action.payloadHash());
    }

    /** Serialização determinística (chaves em ordem) para o hash. */
    String canonical(JsonNode payload) {
        try {
            Object tree = mapper.treeToValue(payload, Object.class);
            return mapper.copy().configure(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
                    .writeValueAsString(tree);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final String COLUMNS =
            "id, conversation_id, user_id, business_id, action_type, payload::text, payload_hash, status, expires_at, appointment_id";

    private RowMapper<PendingAction> rowMapper() {
        return (rs, i) -> {
            JsonNode payload;
            try {
                payload = mapper.readTree(rs.getString(6));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(e);
            }
            return new PendingAction(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                    rs.getObject(4, UUID.class), Type.valueOf(rs.getString(5)), payload, rs.getString(7),
                    Status.valueOf(rs.getString(8)), rs.getTimestamp(9).toInstant(), rs.getObject(10, UUID.class));
        };
    }
}
