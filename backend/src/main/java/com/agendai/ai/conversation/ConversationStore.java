package com.agendai.ai.conversation;

import com.agendai.ai.provider.LlmProvider.ChatEntry;
import com.agendai.ai.provider.LlmProvider.LlmResult;
import com.agendai.ai.provider.LlmProvider.ToolResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Persistência das conversas do assistente. Cada operação é curta e
 * independente: nenhuma transação fica aberta durante a chamada ao modelo.
 * O histórico é somente acrescentado (append-only), nunca reescrito.
 */
@Repository
public class ConversationStore {

    public enum Kind { CUSTOMER, ANALYTICS }

    public record Conversation(UUID id, UUID userId, UUID businessId, Kind kind, Instant createdAt) {}

    public record VisibleMessage(String role, String text, Instant at) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public ConversationStore(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    // ------------------------------------------------------------- conversas

    public UUID create(UUID userId, UUID businessId, Kind kind) {
        return jdbc.queryForObject("INSERT INTO conversations (user_id, business_id, kind) VALUES (?, ?, ?) RETURNING id",
                UUID.class, userId, businessId, kind.name());
    }

    /** Só retorna a conversa se pertencer ao usuário (outro usuário = inexistente). */
    public Optional<Conversation> findOwned(UUID conversationId, UUID userId) {
        return jdbc.query("SELECT id, user_id, business_id, kind, created_at FROM conversations WHERE id = ? AND user_id = ?",
                (rs, i) -> new Conversation(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), Kind.valueOf(rs.getString(4)), rs.getTimestamp(5).toInstant()),
                conversationId, userId).stream().findFirst();
    }

    public List<Conversation> listOwned(UUID userId, UUID businessId, Kind kind) {
        return jdbc.query("""
                SELECT id, user_id, business_id, kind, created_at FROM conversations
                 WHERE user_id = ? AND business_id = ? AND kind = ? ORDER BY updated_at DESC LIMIT 20""",
                (rs, i) -> new Conversation(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), Kind.valueOf(rs.getString(4)), rs.getTimestamp(5).toInstant()),
                userId, businessId, kind.name());
    }

    /** Trava a conversa por até 3 minutos. @return false se outra mensagem já está em processamento. */
    public boolean tryAcquire(UUID conversationId) {
        return jdbc.update("""
                UPDATE conversations SET busy_until = now() + interval '3 minutes', updated_at = now()
                 WHERE id = ? AND (busy_until IS NULL OR busy_until < now())""", conversationId) == 1;
    }

    public void release(UUID conversationId) {
        jdbc.update("UPDATE conversations SET busy_until = NULL WHERE id = ?", conversationId);
    }

    // ------------------------------------------------------------- mensagens

    public int countMessages(UUID conversationId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM conversation_messages WHERE conversation_id = ?",
                Integer.class, conversationId);
        return n == null ? 0 : n;
    }

    public void appendUser(UUID conversationId, String text) {
        insert(conversationId, "USER", text, null, 0, 0);
    }

    public void appendEvent(UUID conversationId, String text) {
        insert(conversationId, "EVENT", text, null, 0, 0);
    }

    public void appendAssistant(UUID conversationId, LlmResult result) {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("provider", result.provider());
        payload.put("payload", result.payload());
        insert(conversationId, "ASSISTANT", result.text(), payload,
                result.usage().inputTokens() + result.usage().cacheReadTokens() + result.usage().cacheWriteTokens(),
                result.usage().outputTokens());
    }

    /** Resposta escrita pelo próprio sistema (ex.: limite de etapas atingido). */
    public void appendSystemAuthoredAssistant(UUID conversationId, String text) {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("provider", "agendai");
        insert(conversationId, "ASSISTANT", text, payload, 0, 0);
    }

    public void appendToolResults(UUID conversationId, List<ToolResult> results) {
        ObjectNode payload = mapper.createObjectNode();
        var array = payload.putArray("results");
        for (ToolResult r : results) {
            array.addObject().put("id", r.toolCallId()).put("content", r.content()).put("isError", r.isError());
        }
        insert(conversationId, "TOOL", null, payload, 0, 0);
    }

    public List<ChatEntry> history(UUID conversationId) {
        List<ChatEntry> entries = new ArrayList<>();
        jdbc.query("SELECT role, content, tool_payload::text FROM conversation_messages WHERE conversation_id = ? ORDER BY id",
                rs -> {
                    String role = rs.getString(1);
                    String content = rs.getString(2);
                    JsonNode payload = read(rs.getString(3));
                    switch (role) {
                        case "USER" -> entries.add(new ChatEntry.UserText(content));
                        case "EVENT" -> entries.add(new ChatEntry.SystemEvent(content));
                        case "ASSISTANT" -> entries.add(new ChatEntry.AssistantTurn(
                                payload.path("provider").asText(null),
                                payload.hasNonNull("payload") ? payload.get("payload").asText() : null, content));
                        case "TOOL" -> {
                            List<ToolResult> results = new ArrayList<>();
                            payload.path("results").forEach(n -> results.add(new ToolResult(n.path("id").asText(),
                                    n.path("content").asText(), n.path("isError").asBoolean())));
                            entries.add(new ChatEntry.ToolResults(results));
                        }
                        default -> { }
                    }
                }, conversationId);
        return entries;
    }

    /** Mensagens exibíveis ao usuário (sem conteúdo interno de ferramentas). */
    public List<VisibleMessage> visible(UUID conversationId) {
        return jdbc.query("""
                SELECT role, content, created_at FROM conversation_messages
                 WHERE conversation_id = ? AND role IN ('USER', 'ASSISTANT', 'EVENT')
                   AND content IS NOT NULL AND content <> ''
                 ORDER BY id""",
                (rs, i) -> new VisibleMessage(rs.getString(1).toLowerCase(), rs.getString(2), rs.getTimestamp(3).toInstant()),
                conversationId);
    }

    // ---------------------------------------------------- consumo (custos)

    public void addUsage(UUID businessId, long inputTokens, long outputTokens) {
        jdbc.update("""
                INSERT INTO ai_usage (business_id, period_month, input_tokens, output_tokens, requests)
                VALUES (?, ?, ?, ?, 1)
                ON CONFLICT (business_id, period_month) DO UPDATE SET
                  input_tokens = ai_usage.input_tokens + EXCLUDED.input_tokens,
                  output_tokens = ai_usage.output_tokens + EXCLUDED.output_tokens,
                  requests = ai_usage.requests + 1""",
                businessId, currentMonth(), inputTokens, outputTokens);
    }

    public long monthTokens(UUID businessId) {
        Long n = jdbc.queryForObject(
                "SELECT COALESCE(sum(input_tokens + output_tokens), 0) FROM ai_usage WHERE business_id = ? AND period_month = ?",
                Long.class, businessId, currentMonth());
        return n == null ? 0 : n;
    }

    private static LocalDate currentMonth() {
        return LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1);
    }

    // ------------------------------------------------------------- helpers

    private void insert(UUID conversationId, String role, String content, JsonNode payload, long in, long out) {
        try {
            jdbc.update("""
                    INSERT INTO conversation_messages (conversation_id, role, content, tool_payload, input_tokens, output_tokens)
                    VALUES (?, ?, ?, ?::jsonb, ?, ?)""",
                    conversationId, role, content, payload == null ? null : mapper.writeValueAsString(payload),
                    (int) Math.min(in, Integer.MAX_VALUE), (int) Math.min(out, Integer.MAX_VALUE));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        jdbc.update("UPDATE conversations SET updated_at = ? WHERE id = ?", Timestamp.from(Instant.now()), conversationId);
    }

    private JsonNode read(String json) {
        if (json == null) {
            return mapper.createObjectNode();
        }
        try {
            return mapper.readTree(json);
        } catch (JsonProcessingException e) {
            return mapper.createObjectNode();
        }
    }
}
