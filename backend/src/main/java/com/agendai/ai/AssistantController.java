package com.agendai.ai;

import com.agendai.ai.AssistantDtos.ActionOutcome;
import com.agendai.ai.AssistantDtos.ConversationView;
import com.agendai.ai.AssistantDtos.Reply;
import com.agendai.ai.AssistantDtos.SendMessage;
import com.agendai.ai.AssistantDtos.StartConversation;
import com.agendai.ai.conversation.ConversationStore;
import com.agendai.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Assistente de IA")
@RestController
@RequestMapping("/api/v1/assistant")
public class AssistantController {

    private final AssistantService assistant;
    private final AssistantActionService actions;

    public AssistantController(AssistantService assistant, AssistantActionService actions) {
        this.assistant = assistant;
        this.actions = actions;
    }

    @Operation(summary = "Indica se a IA está configurada neste ambiente")
    @GetMapping("/status")
    public AssistantDtos.Status status() {
        return assistant.status();
    }

    @Operation(summary = "Inicia conversa: CUSTOMER (agendamento) ou ANALYTICS (somente ADMIN do negócio)")
    @PostMapping("/conversations")
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationView start(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody StartConversation in) {
        return assistant.start(user, in.businessId(), in.kind());
    }

    @GetMapping("/conversations")
    public List<ConversationView> list(@AuthenticationPrincipal AuthUser user, @RequestParam UUID businessId,
                                       @RequestParam(defaultValue = "CUSTOMER") ConversationStore.Kind kind) {
        return assistant.list(user, businessId, kind);
    }

    @GetMapping("/conversations/{id}")
    public ConversationView get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return assistant.view(user, id);
    }

    @Operation(summary = "Envia uma mensagem ao assistente")
    @PostMapping("/conversations/{id}/messages")
    public Reply send(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody SendMessage in) {
        return assistant.send(user, id, in.text());
    }

    @Operation(summary = "Confirma uma ação proposta pela IA (executa com revalidação completa)")
    @PostMapping("/conversations/{id}/actions/{actionId}/confirm")
    public ActionOutcome confirm(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @PathVariable UUID actionId) {
        return actions.confirm(user, id, actionId);
    }

    @Operation(summary = "Recusa uma ação proposta pela IA")
    @PostMapping("/conversations/{id}/actions/{actionId}/reject")
    public ActionOutcome reject(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @PathVariable UUID actionId) {
        return actions.reject(user, id, actionId);
    }
}
