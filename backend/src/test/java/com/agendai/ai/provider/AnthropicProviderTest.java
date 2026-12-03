package com.agendai.ai.provider;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.ai.AiProperties;
import com.agendai.ai.provider.LlmProvider.ChatEntry;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Conversões do provedor Anthropic, sem rede: formato das mensagens, ordem dos
 * blocos e preservação integral da resposta (incluindo raciocínio) entre turnos.
 */
class AnthropicProviderTest {

    private static final String RESPONSE = """
            {"id":"msg_01","type":"message","role":"assistant","model":"claude-opus-5-5",
             "content":[
               {"type":"thinking","thinking":"","signature":"sig-abc-123"},
               {"type":"text","text":"Vou verificar os horários."},
               {"type":"tool_use","id":"toolu_01","name":"consultar_disponibilidade",
                "input":{"servico_id":"s1","data":"2026-12-09"}}
             ],
             "stop_reason":"tool_use","stop_sequence":null,
             "usage":{"input_tokens":1200,"output_tokens":80,"cache_read_input_tokens":900,"cache_creation_input_tokens":0}}""";

    private final AiProperties props = new AiProperties("anthropic", "test-key", "claude-opus-5-5", "medium", true,
            Duration.ofSeconds(60), 6, 16000, 1_000_000, 10, 1000, 80, Duration.ofMinutes(10));
    private final AnthropicProvider provider = new AnthropicProvider(props);
    private final ObjectMapper mapper = ObjectMappers.jsonMapper();

    @Test
    void parsesToolUseTextUsageAndStopReason() throws Exception {
        Message message = mapper.readValue(RESPONSE, Message.class);
        LlmProvider.LlmResult result = provider.toResult(message);

        assertThat(result.stop()).isEqualTo(LlmProvider.Stop.TOOL_USE);
        assertThat(result.text()).isEqualTo("Vou verificar os horários.");
        assertThat(result.toolCalls()).singleElement().satisfies(call -> {
            assertThat(call.id()).isEqualTo("toolu_01");
            assertThat(call.name()).isEqualTo("consultar_disponibilidade");
            assertThat(call.input().path("data").asText()).isEqualTo("2026-12-09");
        });
        assertThat(result.usage().cacheReadTokens()).isEqualTo(900);
        assertThat(result.payload()).contains("sig-abc-123");
    }

    @Test
    void resendsPreviousResponseUnchangedAndGroupsToolResultsFirst() throws Exception {
        LlmProvider.LlmResult first = provider.toResult(mapper.readValue(RESPONSE, Message.class));
        List<ChatEntry> history = List.of(
                new ChatEntry.UserText("Quero um corte amanhã"),
                new ChatEntry.AssistantTurn("anthropic", first.payload(), first.text()),
                new ChatEntry.ToolResults(List.of(new LlmProvider.ToolResult("toolu_01", "{\"horarios_livres\":[]}", false))),
                new ChatEntry.SystemEvent("O cliente CONFIRMOU a proposta X."));

        List<MessageParam> messages = provider.toMessages(history);
        assertThat(messages).hasSize(3); // user, assistant, user (resultados + evento juntos)

        String json = mapper.writeValueAsString(messages);
        assertThat(json).contains("sig-abc-123"); // bloco de raciocínio devolvido intacto
        assertThat(json.indexOf("tool_result")).isLessThan(json.indexOf("Evento registrado pelo sistema"));
    }

    @Test
    void stableSystemIsCachedAndFallbackIsRequested() throws Exception {
        MessageCreateParams params = provider.buildParams(new LlmProvider.LlmRequest(
                "instruções fixas", "contexto variável", List.of(new ChatEntry.UserText("oi")), List.of()));
        String body = mapper.writeValueAsString(params._body());

        assertThat(body).contains("\"cache_control\"");
        assertThat(body.indexOf("instruções fixas")).isLessThan(body.indexOf("contexto variável"));
        assertThat(body).contains("\"effort\":\"medium\"").contains("claude-opus-5-5");
        assertThat(params._additionalBodyProperties()).containsKey("fallbacks");
    }

    @Test
    void responseFromAnotherProviderDegradesToText() {
        List<MessageParam> messages = provider.toMessages(List.of(
                new ChatEntry.UserText("oi"),
                new ChatEntry.AssistantTurn("outro", "{\"qualquer\":true}", "Olá!")));
        assertThat(messages).hasSize(2);
    }
}
