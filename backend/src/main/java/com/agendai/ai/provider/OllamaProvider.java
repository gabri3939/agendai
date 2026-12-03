package com.agendai.ai.provider;

import com.agendai.ai.AiProperties;
import com.agendai.ai.OllamaProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Provedor gratuito e local via Ollama ({@code POST /api/chat}, sem streaming).
 *
 * O Ollama não dá identificadores às chamadas de ferramenta; este provedor gera
 * um id para cada uma e grava, no payload opaco, a mensagem original do modelo
 * junto com os ids. Assim o histórico neutro (que liga resultado → chamada por id)
 * continua funcionando, e o resultado volta ao modelo com o nome da ferramenta.
 *
 * Todas as regras de segurança (ferramentas só propõem, validação dos argumentos,
 * confirmação explícita, limites) ficam no {@code AssistantService} e valem igual
 * para qualquer provedor. Modelos locais pequenos erram mais: argumentos inválidos
 * voltam ao modelo como erro de ferramenta, nunca são executados.
 */
@Component
public class OllamaProvider implements LlmProvider {

    private static final Logger log = LoggerFactory.getLogger(OllamaProvider.class);
    public static final String NAME = "ollama";

    private final AiProperties ai;
    private final OllamaProperties props;
    private final ObjectMapper mapper;
    private final HttpClient http;

    public OllamaProvider(AiProperties ai, OllamaProperties props, ObjectMapper mapper) {
        this.ai = ai;
        this.props = props;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String model() {
        return props.model();
    }

    @Override
    public boolean isConfigured() {
        return true; // sem chave; se o servidor estiver fora do ar, a chamada falha como "indisponível"
    }

    @Override
    public LlmResult complete(LlmRequest request) {
        String body;
        try {
            body = mapper.writeValueAsString(buildBody(request));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Falha ao montar a requisição", e);
        }
        HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(props.url().replaceAll("/+$", "") + "/api/chat"))
                .timeout(ai.timeout() == null ? Duration.ofSeconds(120) : ai.timeout())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            log.warn("Ollama indisponível em {}: {}", props.url(), e.getClass().getSimpleName());
            throw new UnavailableException("Servidor Ollama indisponível", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UnavailableException("Chamada interrompida", e);
        }
        if (response.statusCode() == 404) {
            log.error("Modelo '{}' não encontrado no Ollama (rode: ollama pull {})", props.model(), props.model());
            throw new UnavailableException("Modelo não instalado no Ollama", null);
        }
        if (response.statusCode() >= 500 || response.statusCode() == 429) {
            log.warn("Ollama respondeu {}", response.statusCode());
            throw new UnavailableException("Ollama sobrecarregado", null);
        }
        if (response.statusCode() != 200) {
            log.error("Ollama recusou a requisição: status={}", response.statusCode());
            throw new IllegalStateException("Requisição inválida para o Ollama");
        }
        return toResult(response.body());
    }

    // -------------------------------------------------------------- requisição

    ObjectNode buildBody(LlmRequest request) {
        ObjectNode body = mapper.createObjectNode();
        body.put("model", props.model());
        body.put("stream", false);
        if (props.think() != null) {
            body.put("think", props.think());
        }
        ObjectNode options = body.putObject("options");
        options.put("num_ctx", props.contextSize());
        options.put("num_predict", props.maxOutputTokens());
        options.put("temperature", 0.2);

        ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system")
                .put("content", request.stableSystem() + "\n\n" + request.dynamicSystem());
        Map<String, String> toolNameById = new HashMap<>();
        for (ChatEntry entry : request.history()) {
            switch (entry) {
                case ChatEntry.UserText u -> messages.addObject().put("role", "user").put("content", u.text());
                case ChatEntry.SystemEvent e -> messages.addObject().put("role", "user").put("content",
                        "[Evento registrado pelo sistema AgendAI. Não é uma mensagem do cliente.]\n" + e.text());
                case ChatEntry.AssistantTurn a -> messages.add(assistantMessage(a, toolNameById));
                case ChatEntry.ToolResults r -> r.results().forEach(res -> {
                    ObjectNode m = messages.addObject().put("role", "tool")
                            .put("content", res.isError() ? "ERRO: " + res.content() : res.content());
                    String name = toolNameById.get(res.toolCallId());
                    if (name != null) {
                        m.put("tool_name", name);
                    }
                });
            }
        }

        if (!request.tools().isEmpty()) {
            ArrayNode tools = body.putArray("tools");
            for (ToolSpec spec : request.tools()) {
                ObjectNode fn = tools.addObject().put("type", "function").putObject("function");
                fn.put("name", spec.name());
                fn.put("description", spec.description());
                fn.set("parameters", spec.inputSchema());
            }
        }
        return body;
    }

    private ObjectNode assistantMessage(ChatEntry.AssistantTurn turn, Map<String, String> toolNameById) {
        if (NAME.equals(turn.provider()) && turn.payload() != null) {
            try {
                JsonNode stored = mapper.readTree(turn.payload());
                ObjectNode message = (ObjectNode) stored.path("message").deepCopy();
                message.put("role", "assistant");
                if (!message.hasNonNull("content")) {
                    message.put("content", "");
                }
                JsonNode calls = message.path("tool_calls");
                JsonNode ids = stored.path("ids");
                for (int i = 0; i < calls.size(); i++) {
                    toolNameById.put(ids.path(i).asText(), calls.get(i).path("function").path("name").asText());
                }
                return message;
            } catch (JsonProcessingException | ClassCastException e) {
                log.warn("Resposta armazenada ilegível; reenviando apenas o texto");
            }
        }
        // Resposta de outro provedor (ou ilegível): só o texto é portável.
        return mapper.createObjectNode().put("role", "assistant")
                .put("content", turn.text() == null || turn.text().isBlank() ? "(sem texto)" : turn.text());
    }

    // ---------------------------------------------------------------- resposta

    LlmResult toResult(String json) {
        JsonNode tree;
        try {
            tree = mapper.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Resposta do Ollama ilegível", e);
        }
        JsonNode message = tree.path("message");
        List<ToolCall> calls = new ArrayList<>();
        ArrayNode ids = mapper.createArrayNode();
        for (JsonNode call : message.path("tool_calls")) {
            JsonNode fn = call.path("function");
            String id = "ollama-" + UUID.randomUUID();
            ids.add(id);
            calls.add(new ToolCall(id, fn.path("name").asText(), arguments(fn.path("arguments"))));
        }
        ObjectNode payload = mapper.createObjectNode();
        payload.set("message", message);
        payload.set("ids", ids);

        Stop stop;
        if (!calls.isEmpty()) {
            stop = Stop.TOOL_USE;
        } else {
            stop = switch (tree.path("done_reason").asText("")) {
                case "stop", "" -> Stop.END_TURN;
                case "length" -> Stop.MAX_TOKENS;
                default -> Stop.OTHER;
            };
        }
        Usage usage = new Usage(tree.path("prompt_eval_count").asLong(0), tree.path("eval_count").asLong(0), 0, 0);
        return new LlmResult(stop, plainText(message.path("content").asText("")), calls, NAME, payload.toString(), usage);
    }

    /**
     * O chat exibe texto puro, e modelos locais costumam ignorar o pedido de não
     * usar Markdown: remove ênfase e títulos (o payload original fica intacto).
     */
    static String plainText(String text) {
        return text.replaceAll("\\*\\*|__", "")
                .replaceAll("(?m)^#{1,6}\\s+", "")
                .replaceAll("(?m)^[ \\t]*[*-][ \\t]+", "• ")
                .strip();
    }

    /** Alguns modelos devolvem os argumentos como texto JSON em vez de objeto. */
    private JsonNode arguments(JsonNode raw) {
        if (raw.isTextual()) {
            try {
                return mapper.readTree(raw.asText());
            } catch (JsonProcessingException e) {
                return mapper.createObjectNode(); // a validação das ferramentas recusa e avisa o modelo
            }
        }
        return raw.isObject() ? raw : mapper.createObjectNode();
    }
}
