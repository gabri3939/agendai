package com.agendai.support;

import com.agendai.ai.provider.LlmProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * Provedor de IA roteirizado para testes: cada chamada consome o próximo passo
 * do roteiro. Os passos recebem a requisição (com o histórico real), então
 * podem "ler" resultados de ferramentas anteriores, como o modelo faria.
 */
public class FakeLlmProvider implements LlmProvider {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final Deque<Function<LlmRequest, LlmResult>> script = new ArrayDeque<>();
    private final List<LlmRequest> requests = new CopyOnWriteArrayList<>();
    private final AtomicInteger ids = new AtomicInteger();
    private volatile boolean configured = true;

    @Override
    public String name() {
        return "fake";
    }

    @Override
    public boolean isConfigured() {
        return configured;
    }

    @Override
    public synchronized LlmResult complete(LlmRequest request) {
        requests.add(request);
        Function<LlmRequest, LlmResult> step = script.poll();
        return step == null ? text("Posso ajudar em algo mais?") : step.apply(request);
    }

    public synchronized void reset() {
        script.clear();
        requests.clear();
        configured = true;
    }

    public void setConfigured(boolean configured) {
        this.configured = configured;
    }

    public synchronized FakeLlmProvider then(Function<LlmRequest, LlmResult> step) {
        script.add(step);
        return this;
    }

    public FakeLlmProvider thenTool(String name, String inputJson) {
        return then(req -> toolUse(name, inputJson));
    }

    public FakeLlmProvider thenText(String text) {
        return then(req -> text(text));
    }

    public List<LlmRequest> requests() {
        return requests;
    }

    // ------------------------------------------------------------ construtores

    public LlmResult toolUse(String name, String inputJson) {
        try {
            JsonNode input = MAPPER.readTree(inputJson);
            return new LlmResult(Stop.TOOL_USE, "", List.of(new ToolCall("call_" + ids.incrementAndGet(), name, input)),
                    "fake", null, new Usage(120, 30, 0, 0));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static LlmResult text(String text) {
        return new LlmResult(Stop.END_TURN, text, List.of(), "fake", null, new Usage(100, 20, 0, 0));
    }

    public static LlmResult refusal() {
        return new LlmResult(Stop.REFUSAL, "", List.of(), "fake", null, new Usage(50, 0, 0, 0));
    }

    /** Último resultado de ferramenta presente no histórico (como o modelo o veria). */
    public static JsonNode lastToolResult(LlmRequest request) {
        for (int i = request.history().size() - 1; i >= 0; i--) {
            if (request.history().get(i) instanceof ChatEntry.ToolResults r) {
                try {
                    return MAPPER.readTree(r.results().getLast().content());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        throw new IllegalStateException("Nenhum resultado de ferramenta no histórico");
    }

    public static ToolResult lastToolResultRaw(LlmRequest request) {
        for (int i = request.history().size() - 1; i >= 0; i--) {
            if (request.history().get(i) instanceof ChatEntry.ToolResults r) {
                return r.results().getLast();
            }
        }
        throw new IllegalStateException("Nenhum resultado de ferramenta no histórico");
    }
}
