package com.agendai.ai.tools;

import com.agendai.ai.conversation.PendingActionStore.PendingAction;
import com.agendai.ai.provider.LlmProvider.ToolCall;
import com.agendai.ai.provider.LlmProvider.ToolResult;
import com.agendai.ai.provider.LlmProvider.ToolSpec;
import com.agendai.security.AuthUser;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Conjunto de ferramentas oferecido ao modelo em um tipo de conversa. */
public interface ToolSet {

    List<ToolSpec> specs();

    ToolResult execute(ToolCall call, Context ctx);

    /**
     * Contexto da execução, montado pelo SERVIDOR: usuário autenticado e negócio
     * da conversa. Nenhuma ferramenta aceita id de usuário ou de negócio vindo do modelo.
     */
    final class Context {
        private final AuthUser user;
        private final UUID businessId;
        private final UUID conversationId;
        private final ZoneId zone;
        private final List<PendingAction> createdActions = new ArrayList<>();
        private JsonNode lastSlots;
        private UUID lastSlotsServiceId;

        public Context(AuthUser user, UUID businessId, UUID conversationId, ZoneId zone) {
            this.user = user;
            this.businessId = businessId;
            this.conversationId = conversationId;
            this.zone = zone;
        }

        public AuthUser user() { return user; }
        public UUID businessId() { return businessId; }
        public UUID conversationId() { return conversationId; }
        public ZoneId zone() { return zone; }
        public List<PendingAction> createdActions() { return createdActions; }
        public JsonNode lastSlots() { return lastSlots; }
        public UUID lastSlotsServiceId() { return lastSlotsServiceId; }

        public void rememberSlots(UUID serviceId, JsonNode slots) {
            this.lastSlotsServiceId = serviceId;
            this.lastSlots = slots;
        }
    }
}
