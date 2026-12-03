package com.agendai.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * Porta para o modelo de linguagem. As regras de negócio (ferramentas,
 * confirmação, autorização) não conhecem o provedor: trocar de provedor é
 * escrever outra implementação desta interface.
 */
public interface LlmProvider {

    /** Identificador gravado junto às respostas (para reenviar o conteúdo opaco ao mesmo provedor). */
    String name();

    boolean isConfigured();

    /** Modelo exibido no status; {@code null} usa o configurado em {@code app.ai.model}. */
    default String model() {
        return null;
    }

    LlmResult complete(LlmRequest request);

    // ------------------------------------------------------------- tipos neutros

    /**
     * @param stableSystem  instruções fixas (podem ser cacheadas pelo provedor)
     * @param dynamicSystem contexto que muda (data/hora, nome do negócio)
     */
    record LlmRequest(String stableSystem, String dynamicSystem, List<ChatEntry> history, List<ToolSpec> tools) {}

    record ToolSpec(String name, String description, JsonNode inputSchema) {}

    record ToolCall(String id, String name, JsonNode input) {}

    record ToolResult(String toolCallId, String content, boolean isError) {}

    record Usage(long inputTokens, long outputTokens, long cacheReadTokens, long cacheWriteTokens) {
        public long total() {
            return inputTokens + outputTokens + cacheReadTokens + cacheWriteTokens;
        }
    }

    enum Stop { END_TURN, TOOL_USE, MAX_TOKENS, REFUSAL, PAUSE_TURN, OTHER }

    /**
     * @param payload resposta completa do provedor (JSON opaco). Precisa ser
     *                reenviada intacta nas próximas chamadas (ex.: blocos de
     *                raciocínio que o modelo exige de volta).
     */
    record LlmResult(Stop stop, String text, List<ToolCall> toolCalls, String provider, String payload, Usage usage) {}

    /** Entrada do histórico da conversa, em formato independente de provedor. */
    sealed interface ChatEntry {
        record UserText(String text) implements ChatEntry {}

        /** Evento escrito pelo servidor (nunca pelo usuário ou pelo modelo). */
        record SystemEvent(String text) implements ChatEntry {}

        record AssistantTurn(String provider, String payload, String text) implements ChatEntry {}

        record ToolResults(List<ToolResult> results) implements ChatEntry {}
    }

    /** Falha temporária do provedor (timeout, sobrecarga, limite): tentar mais tarde. */
    class UnavailableException extends RuntimeException {
        public UnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
