package com.agendai.ai.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agendai.ai.AiProperties;
import com.agendai.ai.OllamaProperties;
import com.agendai.ai.provider.LlmProvider.ChatEntry;
import com.agendai.ai.provider.LlmProvider.LlmRequest;
import com.agendai.ai.provider.LlmProvider.LlmResult;
import com.agendai.ai.provider.LlmProvider.Stop;
import com.agendai.ai.provider.LlmProvider.ToolResult;
import com.agendai.ai.provider.LlmProvider.ToolSpec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Conversão de/para o formato do Ollama e chamada HTTP contra um servidor falso. */
class OllamaProviderTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final AiProperties ai = new AiProperties("ollama", null, "claude-opus-5-5", "medium", false,
            Duration.ofSeconds(5), 6, 16000, 2_000_000, 10, 1000, 80, Duration.ofMinutes(10));
    private HttpServer server;

    private OllamaProvider provider(String url) {
        return new OllamaProvider(ai, new OllamaProperties(url, "qwen2.5:7b", 16384, 2048, null), mapper);
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static final String TOOL_CALL_RESPONSE = """
            {"model":"qwen2.5:7b","message":{"role":"assistant","content":"",
             "tool_calls":[{"function":{"name":"consultar_disponibilidade",
               "arguments":{"servico_id":"abc","data":"2030-01-10"}}}]},
             "done":true,"done_reason":"stop","prompt_eval_count":1200,"eval_count":40}
            """;

    @Test
    void toolCallsGetIdsAndResultsGoBackWithTheToolName() throws Exception {
        OllamaProvider p = provider("http://localhost:11434");
        LlmResult result = p.toResult(TOOL_CALL_RESPONSE);

        assertThat(result.stop()).isEqualTo(Stop.TOOL_USE);
        assertThat(result.provider()).isEqualTo("ollama");
        assertThat(result.usage().inputTokens()).isEqualTo(1200);
        assertThat(result.toolCalls()).singleElement().satisfies(c -> {
            assertThat(c.name()).isEqualTo("consultar_disponibilidade");
            assertThat(c.input().path("data").asText()).isEqualTo("2030-01-10");
            assertThat(c.id()).startsWith("ollama-");
        });

        String callId = result.toolCalls().get(0).id();
        JsonNode body = p.buildBody(new LlmRequest("fixo", "contexto", List.of(
                new ChatEntry.UserText("tem horário amanhã?"),
                new ChatEntry.AssistantTurn("ollama", result.payload(), result.text()),
                new ChatEntry.ToolResults(List.of(new ToolResult(callId, "{\"horarios\":[]}", false)))),
                List.of(new ToolSpec("consultar_disponibilidade", "desc", mapper.readTree("{\"type\":\"object\"}")))));

        JsonNode messages = body.path("messages");
        assertThat(messages.get(0).path("role").asText()).isEqualTo("system");
        assertThat(messages.get(0).path("content").asText()).isEqualTo("fixo\n\ncontexto");
        assertThat(messages.get(2).path("tool_calls").get(0).path("function").path("name").asText())
                .isEqualTo("consultar_disponibilidade");
        assertThat(messages.get(3).path("role").asText()).isEqualTo("tool");
        assertThat(messages.get(3).path("tool_name").asText()).isEqualTo("consultar_disponibilidade");
        assertThat(body.path("tools").get(0).path("function").path("name").asText()).isEqualTo("consultar_disponibilidade");
        assertThat(body.path("stream").asBoolean()).isFalse();
        assertThat(body.path("options").path("num_ctx").asInt()).isEqualTo(16384);
    }

    @Test
    void systemEventsAreMarkedAndForeignTurnsKeepOnlyText() {
        JsonNode body = provider("http://localhost:11434").buildBody(new LlmRequest("s", "d", List.of(
                new ChatEntry.SystemEvent("Reserva confirmada"),
                new ChatEntry.AssistantTurn("anthropic", "{\"content\":[]}", "Olá!")), List.of()));
        assertThat(body.path("messages").get(1).path("content").asText()).contains("Evento registrado pelo sistema");
        assertThat(body.path("messages").get(2).path("content").asText()).isEqualTo("Olá!");
        assertThat(body.has("tools")).isFalse();
    }

    @Test
    void textualArgumentsAndLengthStopAreHandled() {
        OllamaProvider p = provider("http://localhost:11434");
        LlmResult call = p.toResult("""
                {"message":{"role":"assistant","content":"","tool_calls":[{"function":{"name":"x","arguments":"{\\"a\\":1}"}}]},"done_reason":"stop"}""");
        assertThat(call.toolCalls().get(0).input().path("a").asInt()).isEqualTo(1);

        LlmResult cut = p.toResult("""
                {"message":{"role":"assistant","content":"texto cortado"},"done_reason":"length"}""");
        assertThat(cut.stop()).isEqualTo(Stop.MAX_TOKENS);
        assertThat(cut.text()).isEqualTo("texto cortado");
    }

    @Test
    void callsTheChatEndpoint() throws Exception {
        AtomicReference<JsonNode> received = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/chat", exchange -> {
            received.set(mapper.readTree(exchange.getRequestBody()));
            byte[] out = """
                    {"message":{"role":"assistant","content":"Olá! Como posso ajudar?"},"done":true,"done_reason":"stop","prompt_eval_count":10,"eval_count":5}"""
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();

        LlmResult result = provider("http://127.0.0.1:" + server.getAddress().getPort() + "/")
                .complete(new LlmRequest("s", "d", List.of(new ChatEntry.UserText("oi")), List.of()));

        assertThat(result.stop()).isEqualTo(Stop.END_TURN);
        assertThat(result.text()).isEqualTo("Olá! Como posso ajudar?");
        assertThat(received.get().path("model").asText()).isEqualTo("qwen2.5:7b");
    }

    @Test
    void missingModelOrServerIsReportedAsUnavailable() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/chat", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        LlmRequest req = new LlmRequest("s", "d", List.of(new ChatEntry.UserText("oi")), List.of());

        assertThatThrownBy(() -> provider("http://127.0.0.1:" + server.getAddress().getPort()).complete(req))
                .isInstanceOf(LlmProvider.UnavailableException.class);
        assertThatThrownBy(() -> provider("http://127.0.0.1:1").complete(req))
                .isInstanceOf(LlmProvider.UnavailableException.class);
    }

    @Test
    void markdownIsReducedToPlainText() {
        assertThat(OllamaProvider.plainText("## Resumo\n- **Serviço:** Corte\n* Preço: R$ 45,00  "))
                .isEqualTo("Resumo\n• Serviço: Corte\n• Preço: R$ 45,00");
    }
}
