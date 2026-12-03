package com.agendai.ai.provider;

import com.agendai.ai.AiProperties;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.InternalServerException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.RequestTimeoutException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.Tool;
import com.anthropic.models.messages.ToolResultBlockParam;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Implementação com o SDK oficial da Anthropic (Messages API, loop manual de ferramentas).
 *
 * Detalhes importantes:
 *  - a resposta inteira do modelo é serializada e devolvida INTACTA nas chamadas
 *    seguintes ({@link Message#toParam()}): o modelo exige de volta os blocos de
 *    raciocínio que produziu, e o histórico só cresce (nunca é editado);
 *  - o prompt fixo vem primeiro, com cache_control, e o contexto variável depois,
 *    para aproveitar o cache de prefixo;
 *  - o raciocínio é adaptativo (sempre ligado no Claude Opus 5.5); a profundidade
 *    é controlada pelo "effort";
 *  - com refusalFallback, recusas de classificadores de segurança são roteadas
 *    pelo servidor para um modelo alternativo (parâmetro "fallbacks").
 */
@Component
public class AnthropicProvider implements LlmProvider {

    private static final Logger log = LoggerFactory.getLogger(AnthropicProvider.class);
    public static final String NAME = "anthropic";
    private static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";

    private final AiProperties props;
    private final JsonMapper sdkMapper = ObjectMappers.jsonMapper();
    private volatile AnthropicClient client;

    public AnthropicProvider(AiProperties props) {
        this.props = props;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean isConfigured() {
        return props.hasApiKey();
    }

    @Override
    public LlmResult complete(LlmRequest request) {
        MessageCreateParams params = buildParams(request);
        Message message;
        try {
            message = client().messages().create(params);
        } catch (RateLimitException | InternalServerException | RequestTimeoutException | AnthropicIoException e) {
            // 429, 5xx (inclui sobrecarga 529), 408 e falhas de rede — já com 2 novas tentativas do SDK
            log.warn("Provedor de IA indisponível: {}", e.getClass().getSimpleName());
            throw new UnavailableException("Provedor temporariamente indisponível", e);
        } catch (UnauthorizedException | PermissionDeniedException e) {
            log.error("Credencial da API de IA recusada (verifique ANTHROPIC_API_KEY)");
            throw new UnavailableException("Credencial recusada", e);
        } catch (BadRequestException e) {
            log.error("Requisição recusada pela API de IA: {}", e.getMessage());
            throw new IllegalStateException("Requisição inválida para o provedor de IA", e);
        } catch (AnthropicServiceException e) {
            log.error("Erro do provedor de IA: status={}", e.statusCode());
            throw new UnavailableException("Erro no provedor", e);
        }
        return toResult(message);
    }

    // -------------------------------------------------------------- requisição

    MessageCreateParams buildParams(LlmRequest request) {
        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(props.model())
                .maxTokens(props.maxOutputTokens())
                .systemOfTextBlockParams(List.of(
                        TextBlockParam.builder()
                                .text(request.stableSystem())
                                .cacheControl(CacheControlEphemeral.builder().build())
                                .build(),
                        TextBlockParam.builder().text(request.dynamicSystem()).build()))
                .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.of(props.effort())).build())
                .messages(toMessages(request.history()));
        for (ToolSpec spec : request.tools()) {
            builder.addTool(toTool(spec));
        }
        if (props.refusalFallback()) {
            builder.putAdditionalHeader("anthropic-beta", FALLBACK_BETA);
            builder.putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        }
        return builder.build();
    }

    /**
     * Converte o histórico neutro. Entradas consecutivas de "usuário" (texto,
     * eventos do sistema, resultados de ferramentas) viram UMA mensagem, com os
     * tool_result primeiro, como a API exige.
     */
    List<MessageParam> toMessages(List<ChatEntry> history) {
        List<MessageParam> out = new ArrayList<>();
        List<ContentBlockParam> toolResults = new ArrayList<>();
        List<ContentBlockParam> texts = new ArrayList<>();
        Runnable flushUser = () -> {
            if (!toolResults.isEmpty() || !texts.isEmpty()) {
                List<ContentBlockParam> blocks = new ArrayList<>(toolResults);
                blocks.addAll(texts);
                out.add(MessageParam.ofUserOfContentBlockParams(blocks));
                toolResults.clear();
                texts.clear();
            }
        };
        for (ChatEntry entry : history) {
            switch (entry) {
                case ChatEntry.UserText u -> texts.add(text(u.text()));
                case ChatEntry.SystemEvent e -> texts.add(text(
                        "[Evento registrado pelo sistema AgendAI — não é uma mensagem do cliente]\n" + e.text()));
                case ChatEntry.ToolResults r -> r.results().forEach(res -> toolResults.add(
                        ContentBlockParam.ofToolResult(ToolResultBlockParam.builder()
                                .toolUseId(res.toolCallId())
                                .content(res.content())
                                .isError(res.isError())
                                .build())));
                case ChatEntry.AssistantTurn a -> {
                    flushUser.run();
                    out.add(assistantParam(a));
                }
            }
        }
        flushUser.run();
        return out;
    }

    private MessageParam assistantParam(ChatEntry.AssistantTurn turn) {
        if (NAME.equals(turn.provider()) && turn.payload() != null) {
            try {
                return sdkMapper.readValue(turn.payload(), Message.class).toParam();
            } catch (JsonProcessingException e) {
                log.warn("Resposta armazenada ilegível; reenviando apenas o texto");
            }
        }
        // Resposta de outro provedor: só o texto é portável.
        return MessageParam.ofAssistantOfContentBlockParams(List.of(text(
                turn.text() == null || turn.text().isBlank() ? "(sem texto)" : turn.text())));
    }

    private Tool toTool(ToolSpec spec) {
        Tool.InputSchema.Properties.Builder properties = Tool.InputSchema.Properties.builder();
        JsonNode props = spec.inputSchema().path("properties");
        for (Iterator<Map.Entry<String, JsonNode>> it = props.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> field = it.next();
            properties.putAdditionalProperty(field.getKey(), JsonValue.from(sdkMapper.convertValue(field.getValue(), Object.class)));
        }
        List<String> required = new ArrayList<>();
        spec.inputSchema().path("required").forEach(n -> required.add(n.asText()));
        return Tool.builder()
                .name(spec.name())
                .description(spec.description())
                .inputSchema(Tool.InputSchema.builder()
                        .properties(properties.build())
                        .required(required)
                        .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                        .build())
                .build();
    }

    private static ContentBlockParam text(String value) {
        return ContentBlockParam.ofText(TextBlockParam.builder().text(value).build());
    }

    // ---------------------------------------------------------------- resposta

    LlmResult toResult(Message message) {
        String payload;
        JsonNode tree;
        try {
            payload = sdkMapper.writeValueAsString(message);
            tree = sdkMapper.readTree(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Resposta do provedor ilegível", e);
        }
        StringBuilder text = new StringBuilder();
        List<ToolCall> calls = new ArrayList<>();
        for (JsonNode block : tree.path("content")) {
            switch (block.path("type").asText()) {
                case "text" -> {
                    if (!text.isEmpty()) {
                        text.append("\n\n");
                    }
                    text.append(block.path("text").asText());
                }
                case "tool_use" -> calls.add(new ToolCall(block.path("id").asText(), block.path("name").asText(),
                        block.path("input")));
                default -> { /* raciocínio e outros blocos: preservados no payload */ }
            }
        }
        var usage = message.usage();
        Usage u = new Usage(usage.inputTokens(), usage.outputTokens(),
                usage.cacheReadInputTokens().orElse(0L), usage.cacheCreationInputTokens().orElse(0L));
        return new LlmResult(mapStop(message), text.toString().strip(), calls, NAME, payload, u);
    }

    private static Stop mapStop(Message message) {
        String reason = message.stopReason().map(r -> r.asString()).orElse("");
        return switch (reason) {
            case "end_turn", "stop_sequence" -> Stop.END_TURN;
            case "tool_use" -> Stop.TOOL_USE;
            case "max_tokens", "model_context_window_exceeded" -> Stop.MAX_TOKENS;
            case "refusal" -> Stop.REFUSAL;
            case "pause_turn" -> Stop.PAUSE_TURN;
            default -> Stop.OTHER;
        };
    }

    private AnthropicClient client() {
        if (!props.hasApiKey()) {
            throw new UnavailableException("IA não configurada", null);
        }
        AnthropicClient c = client;
        if (c == null) {
            synchronized (this) {
                if (client == null) {
                    client = AnthropicOkHttpClient.builder()
                            .apiKey(props.apiKey())
                            .timeout(props.timeout())
                            .maxRetries(2)
                            .build();
                }
                c = client;
            }
        }
        return c;
    }
}
