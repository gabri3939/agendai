package com.agendai.ai;

import com.agendai.ai.conversation.ConversationStore;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentView;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AssistantDtos {

    private AssistantDtos() {}

    public record StartConversation(@NotNull UUID businessId, @NotNull ConversationStore.Kind kind) {}

    public record SendMessage(@NotBlank @Size(max = 1000) String text) {}

    /** provider: "ollama" (local), "anthropic" (externo) ou outro; usado pela Política de Privacidade. */
    public record Status(boolean configured, String model, String provider) {}

    public record MessageView(String role, String text, Instant at) {}

    /** Ação aguardando confirmação. O resumo é montado pelo SERVIDOR (dados reais), nunca pelo modelo. */
    public record ActionView(UUID id, String type, String status, Instant expiresAt, JsonNode summary) {}

    /** Horário sugerido pela última consulta de disponibilidade (dados reais, para exibir como atalhos). */
    public record SlotSuggestion(String startsAt, String time, List<String> professionals) {}

    public record ConversationView(UUID id, UUID businessId, ConversationStore.Kind kind, List<MessageView> messages,
                                   List<ActionView> pendingActions) {}

    public record Reply(UUID conversationId, MessageView message, List<ActionView> pendingActions,
                        List<SlotSuggestion> slots, UUID slotsServiceId) {}

    public record ActionOutcome(UUID actionId, String status, String message, AppointmentView appointment,
                                JsonNode alternatives) {}
}
