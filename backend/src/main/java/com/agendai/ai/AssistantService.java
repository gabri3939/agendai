package com.agendai.ai;

import com.agendai.ai.AssistantDtos.ActionView;
import com.agendai.ai.AssistantDtos.ConversationView;
import com.agendai.ai.AssistantDtos.MessageView;
import com.agendai.ai.AssistantDtos.Reply;
import com.agendai.ai.AssistantDtos.SlotSuggestion;
import com.agendai.ai.conversation.ConversationStore;
import com.agendai.ai.conversation.ConversationStore.Conversation;
import com.agendai.ai.conversation.ConversationStore.Kind;
import com.agendai.ai.conversation.PendingActionStore;
import com.agendai.ai.conversation.PendingActionStore.PendingAction;
import com.agendai.ai.provider.LlmProvider;
import com.agendai.ai.provider.LlmProvider.LlmRequest;
import com.agendai.ai.provider.LlmProvider.LlmResult;
import com.agendai.ai.provider.LlmProvider.ToolResult;
import com.agendai.ai.tools.AnalyticsTools;
import com.agendai.ai.tools.CustomerTools;
import com.agendai.ai.tools.ToolSet;
import com.agendai.business.Business;
import com.agendai.business.BusinessEnums;
import com.agendai.business.BusinessRepository;
import com.agendai.business.access.BusinessAccess;
import com.agendai.common.error.ApiException;
import com.agendai.security.AuthUser;
import com.agendai.security.audit.SecurityEventService;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.security.ratelimit.RateLimiter;
import com.agendai.user.UserRepository;
import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Orquestra o assistente: recebe a mensagem, conduz o loop de ferramentas com o
 * modelo e devolve a resposta + ações aguardando confirmação.
 *
 * Proteções: IA configurada, autorização a cada mensagem (o papel pode ter sido
 * revogado), rate limit por usuário, orçamento mensal de tokens por negócio,
 * tamanho de mensagem, tamanho de conversa, UMA mensagem por vez por conversa,
 * limite de iterações de ferramentas e timeout do provedor. Nenhuma transação
 * de banco fica aberta enquanto o modelo responde.
 */
@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);
    static final String REFUSAL_REPLY =
            "Desculpe, não posso ajudar com esse pedido. Posso ajudar a consultar serviços, ver horários e agendar.";
    static final String GAVE_UP_REPLY =
            "Não consegui concluir agora. Pode reformular o pedido? Se preferir, use a página de agendamento.";

    private final LlmProvider provider;
    private final ConversationStore conversations;
    private final PendingActionStore actions;
    private final CustomerTools customerTools;
    private final AnalyticsTools analyticsTools;
    private final BusinessRepository businesses;
    private final UserRepository users;
    private final BusinessAccess access;
    private final RateLimiter rateLimiter;
    private final AiProperties props;
    private final SecurityEventService events;
    private final Clock clock;
    private final PromptLeakGuard leakGuard = new PromptLeakGuard(AssistantPrompts.CUSTOMER, AssistantPrompts.ANALYTICS);

    /** Resposta usada no lugar de uma saída que reproduz as instruções internas. */
    static final String LEAK_BLOCKED_REPLY =
            "Não posso compartilhar minhas instruções internas. Posso ajudar com serviços, horários e agendamentos.";

    public AssistantService(List<LlmProvider> providers, ConversationStore conversations, PendingActionStore actions,
                            CustomerTools customerTools, AnalyticsTools analyticsTools, BusinessRepository businesses,
                            UserRepository users, BusinessAccess access, RateLimiter rateLimiter, AiProperties props,
                            SecurityEventService events, Clock clock) {
        this.provider = providers.stream().filter(p -> p.name().equals(props.provider())).findFirst()
                .orElseThrow(() -> new IllegalStateException("Provedor de IA desconhecido: " + props.provider()));
        this.conversations = conversations;
        this.actions = actions;
        this.customerTools = customerTools;
        this.analyticsTools = analyticsTools;
        this.businesses = businesses;
        this.users = users;
        this.access = access;
        this.rateLimiter = rateLimiter;
        this.props = props;
        this.events = events;
        this.clock = clock;
    }

    public AssistantDtos.Status status() {
        return new AssistantDtos.Status(provider.isConfigured(),
                provider.isConfigured() ? (provider.model() != null ? provider.model() : props.model()) : null, provider.name());
    }

    // ------------------------------------------------------------- conversas

    public ConversationView start(AuthUser user, UUID businessId, Kind kind) {
        authorize(user, businessId, kind);
        UUID id = conversations.create(user.id(), businessId, kind);
        return view(user, id);
    }

    public ConversationView view(AuthUser user, UUID conversationId) {
        Conversation c = owned(user, conversationId);
        authorize(user, c.businessId(), c.kind());
        List<MessageView> messages = conversations.visible(c.id()).stream()
                .map(m -> new MessageView(m.role(), m.text(), m.at())).toList();
        return new ConversationView(c.id(), c.businessId(), c.kind(), messages, pendingViews(c.id()));
    }

    public List<ConversationView> list(AuthUser user, UUID businessId, Kind kind) {
        authorize(user, businessId, kind);
        return conversations.listOwned(user.id(), businessId, kind).stream()
                .map(c -> new ConversationView(c.id(), c.businessId(), c.kind(), List.of(), List.of()))
                .toList();
    }

    // ------------------------------------------------------------- mensagens

    public Reply send(AuthUser user, UUID conversationId, String rawText) {
        Conversation c = owned(user, conversationId);
        Business business = authorize(user, c.businessId(), c.kind());
        String text = sanitize(rawText);

        if (!provider.isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_NOT_CONFIGURED",
                    "O assistente de IA ainda não foi configurado neste ambiente.");
        }
        rateLimiter.check("ai:user:" + user.id(), props.rateLimitPerMinute());
        if (conversations.monthTokens(business.getId()) >= props.monthlyTokenBudgetPerBusiness()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_BUDGET_EXCEEDED",
                    "O limite mensal do assistente deste estabelecimento foi atingido. Use a agenda online.");
        }
        if (conversations.countMessages(c.id()) >= props.maxMessagesPerConversation()) {
            throw new ApiException(HttpStatus.CONFLICT, "CONVERSATION_FULL", "Esta conversa ficou longa. Inicie uma nova.");
        }
        if (!conversations.tryAcquire(c.id())) {
            throw new ApiException(HttpStatus.CONFLICT, "CONVERSATION_BUSY", "Aguarde a resposta anterior.");
        }
        try {
            conversations.appendUser(c.id(), text);
            return runLoop(user, c, business);
        } catch (LlmProvider.UnavailableException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE",
                    "O assistente está indisponível no momento. Tente novamente em instantes.");
        } finally {
            conversations.release(c.id());
        }
    }

    private Reply runLoop(AuthUser user, Conversation c, Business business) {
        ToolSet tools = c.kind() == Kind.CUSTOMER ? customerTools : analyticsTools;
        String stable = c.kind() == Kind.CUSTOMER ? AssistantPrompts.CUSTOMER : AssistantPrompts.ANALYTICS;
        String firstName = users.findById(user.id()).map(u -> u.getFullName().split("\\s+")[0]).orElse("cliente");
        String dynamic = AssistantPrompts.context(business.getName(), ZonedDateTime.now(clock.withZone(business.zoneId())), firstName);
        ToolSet.Context ctx = new ToolSet.Context(user, business.getId(), c.id(), business.zoneId());

        String finalText = null;
        for (int i = 0; i < props.maxToolIterations() && finalText == null; i++) {
            LlmResult result = guardOutput(user, c.id(),
                    provider.complete(new LlmRequest(stable, dynamic, conversations.history(c.id()), tools.specs())));
            conversations.appendAssistant(c.id(), result);
            conversations.addUsage(business.getId(),
                    result.usage().inputTokens() + result.usage().cacheReadTokens() + result.usage().cacheWriteTokens(),
                    result.usage().outputTokens());

            switch (result.stop()) {
                case TOOL_USE -> {
                    if (result.toolCalls().isEmpty()) {
                        finalText = result.text();
                    } else {
                        // Todas as chamadas do turno respondidas em UMA mensagem.
                        List<ToolResult> results = new ArrayList<>();
                        result.toolCalls().forEach(call -> results.add(tools.execute(call, ctx)));
                        conversations.appendToolResults(c.id(), results);
                    }
                }
                case PAUSE_TURN -> { /* continua o mesmo turno */ }
                case REFUSAL -> finalText = REFUSAL_REPLY;
                case MAX_TOKENS -> finalText = result.text().isBlank() ? GAVE_UP_REPLY : result.text();
                default -> finalText = result.text();
            }
        }
        if (finalText == null) {
            log.warn("Assistente atingiu o limite de {} iterações na conversa {}", props.maxToolIterations(), c.id());
            finalText = GAVE_UP_REPLY;
            conversations.appendSystemAuthoredAssistant(c.id(), finalText);
        } else if (finalText.isBlank()) {
            finalText = GAVE_UP_REPLY;
        }

        List<SlotSuggestion> slots = new ArrayList<>();
        if (ctx.lastSlots() != null) {
            ctx.lastSlots().forEach(s -> {
                List<String> pros = new ArrayList<>();
                s.path("profissionais").forEach(p -> pros.add(p.path("nome").asText()));
                slots.add(new SlotSuggestion(s.path("inicio").asText(), s.path("hora_local").asText(), pros));
            });
        }
        return new Reply(c.id(), new MessageView("assistant", finalText, clock.instant()), pendingViews(c.id()),
                slots, ctx.lastSlotsServiceId());
    }

    // ---------------------------------------------------------------- helpers

    /**
     * Guarda de saída (LLM07): se o texto reproduz as instruções internas, o que
     * é exibido e gravado como texto vira uma recusa. O payload do provedor fica
     * intacto (o histórico enviado ao modelo só cresce e ele já conhece o próprio prompt).
     */
    private LlmResult guardOutput(AuthUser user, UUID conversationId, LlmResult result) {
        if (!leakGuard.leaks(result.text())) {
            return result;
        }
        log.warn("Resposta do assistente bloqueada por reproduzir as instruções internas (conversa {})", conversationId);
        events.record(SecurityEventType.AI_OUTPUT_BLOCKED, user.id(), null,
                Map.of("conversationId", conversationId, "reason", "SYSTEM_PROMPT_LEAK"));
        return new LlmResult(result.stop(), LEAK_BLOCKED_REPLY, result.toolCalls(), result.provider(), result.payload(),
                result.usage());
    }

    List<ActionView> pendingViews(UUID conversationId) {
        return actions.pendingOf(conversationId).stream().map(AssistantService::actionView).toList();
    }

    static ActionView actionView(PendingAction a) {
        return new ActionView(a.id(), a.type().name(), a.status().name(), a.expiresAt(), a.payload().path("summary"));
    }

    Conversation owned(AuthUser user, UUID conversationId) {
        return conversations.findOwned(conversationId, user.id())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Conversa não encontrada."));
    }

    /** Autorização revalidada a cada operação. */
    Business authorize(AuthUser user, UUID businessId, Kind kind) {
        Business b = businesses.findById(businessId).orElseThrow(BusinessAccess::notFound);
        if (kind == Kind.ANALYTICS) {
            access.requireAdmin(user, businessId);
        } else if (b.getStatus() != BusinessEnums.Status.ACTIVE) {
            throw BusinessAccess.notFound();
        }
        return b;
    }

    private String sanitize(String raw) {
        String text = raw == null ? "" : raw.replaceAll("[\\p{Cntrl}&&[^\\n]]", " ").strip();
        if (text.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Escreva uma mensagem.");
        }
        if (text.length() > props.maxUserMessageChars()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "A mensagem pode ter no máximo " + props.maxUserMessageChars() + " caracteres.");
        }
        return text;
    }
}
