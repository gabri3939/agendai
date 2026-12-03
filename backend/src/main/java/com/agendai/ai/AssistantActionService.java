package com.agendai.ai;

import com.agendai.ai.AssistantDtos.ActionOutcome;
import com.agendai.ai.conversation.ConversationStore;
import com.agendai.ai.conversation.ConversationStore.Conversation;
import com.agendai.ai.conversation.PendingActionStore;
import com.agendai.ai.conversation.PendingActionStore.PendingAction;
import com.agendai.ai.conversation.PendingActionStore.Status;
import com.agendai.common.error.ApiException;
import com.agendai.scheduling.AppointmentHistory.Source;
import com.agendai.scheduling.AppointmentService;
import com.agendai.scheduling.BookingFacade;
import com.agendai.scheduling.SlotUnavailableException;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentView;
import com.agendai.scheduling.dto.SchedulingDtos.BookingRequest;
import com.agendai.security.AuthUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Executa (ou recusa) uma ação proposta pela IA, SOMENTE por pedido explícito
 * do próprio cliente na interface. A IA nunca chama este serviço.
 *
 * Garantias:
 *  - a ação precisa ser do usuário E da conversa informada (senão 404);
 *  - precisa estar pendente e dentro da validade;
 *  - o payload precisa bater com o hash gravado (o que é executado é exatamente
 *    o que foi exibido);
 *  - tudo é revalidado pelas regras normais de agendamento (disponibilidade,
 *    trava por profissional, prazo de cancelamento, autorização);
 *  - a reserva usa a chave de idempotência "ai-{acao}": confirmações repetidas
 *    (duplo clique, reenvio) nunca criam duas reservas.
 */
@Service
public class AssistantActionService {

    private final PendingActionStore actions;
    private final ConversationStore conversations;
    private final AssistantService assistant;
    private final BookingFacade booking;
    private final AppointmentService appointments;
    private final TransactionTemplate tx;
    private final ObjectMapper mapper;
    private final Clock clock;

    public AssistantActionService(PendingActionStore actions, ConversationStore conversations, AssistantService assistant,
                                  BookingFacade booking, AppointmentService appointments, TransactionTemplate tx,
                                  ObjectMapper mapper, Clock clock) {
        this.actions = actions;
        this.conversations = conversations;
        this.assistant = assistant;
        this.booking = booking;
        this.appointments = appointments;
        this.tx = tx;
        this.mapper = mapper;
        this.clock = clock;
    }

    public ActionOutcome confirm(AuthUser user, UUID conversationId, UUID actionId) {
        Conversation c = assistant.owned(user, conversationId);
        assistant.authorize(user, c.businessId(), c.kind());
        PendingAction action = tx.execute(status -> {
            PendingAction a = load(user, conversationId, actionId);
            if (a.status() == Status.EXECUTED) {
                return a; // confirmação repetida: devolve o mesmo resultado (idempotente)
            }
            requirePending(a);
            if (!actions.intact(a)) {
                actions.resolve(a.id(), Status.FAILED, null);
                throw new ApiException(HttpStatus.CONFLICT, "ACTION_TAMPERED", "Esta ação não pode ser executada.");
            }
            return a;
        });

        return switch (action.type()) {
            case CREATE_APPOINTMENT -> executeBooking(user, c, action);
            case CANCEL_APPOINTMENT -> executeCancel(user, c, action);
        };
    }

    public ActionOutcome reject(AuthUser user, UUID conversationId, UUID actionId) {
        Conversation c = assistant.owned(user, conversationId);
        tx.executeWithoutResult(status -> {
            PendingAction a = load(user, conversationId, actionId);
            requirePending(a);
            actions.resolve(a.id(), Status.REJECTED, null);
        });
        conversations.appendEvent(c.id(), "O cliente RECUSOU a proposta " + actionId + ". Nada foi alterado.");
        return new ActionOutcome(actionId, Status.REJECTED.name(), "Tudo bem, nada foi alterado.", null, null);
    }

    // ------------------------------------------------------------- execução

    private ActionOutcome executeBooking(AuthUser user, Conversation c, PendingAction a) {
        JsonNode p = a.payload();
        BookingRequest request = new BookingRequest(
                UUID.fromString(p.path("businessId").asText()),
                UUID.fromString(p.path("serviceId").asText()),
                p.hasNonNull("professionalId") ? UUID.fromString(p.get("professionalId").asText()) : null,
                OffsetDateTime.parse(p.path("startsAt").asText()),
                p.hasNonNull("notes") ? p.get("notes").asText() : null);
        if (!request.businessId().equals(c.businessId())) {
            throw new ApiException(HttpStatus.CONFLICT, "ACTION_TAMPERED", "Esta ação não pode ser executada.");
        }
        try {
            AppointmentView view = booking.book(user, request, "ai-" + a.id(), Source.AI_ASSISTANT).appointment();
            if (actions.markExecuted(a.id(), view.id())) {
                conversations.appendEvent(c.id(), "O cliente CONFIRMOU a proposta " + a.id() + ". Resultado: agendamento "
                        + view.id() + " criado — " + view.service().name() + " com " + view.professional().name()
                        + " em " + view.startsAt() + ".");
            }
            return new ActionOutcome(a.id(), Status.EXECUTED.name(), "Agendamento confirmado!", view, null);
        } catch (SlotUnavailableException e) {
            actions.resolve(a.id(), Status.FAILED, null);
            conversations.appendEvent(c.id(), "O cliente confirmou a proposta " + a.id()
                    + ", mas o horário deixou de estar disponível. Nada foi agendado. Ofereça outros horários reais.");
            return new ActionOutcome(a.id(), Status.FAILED.name(),
                    "Este horário acabou de ser ocupado. Escolha uma alternativa.", null, mapper.valueToTree(e.alternatives()));
        } catch (ApiException e) {
            actions.resolve(a.id(), Status.FAILED, null);
            conversations.appendEvent(c.id(), "A proposta " + a.id() + " não pôde ser executada: " + e.getMessage());
            return new ActionOutcome(a.id(), Status.FAILED.name(), e.getMessage(), null, null);
        }
    }

    private ActionOutcome executeCancel(AuthUser user, Conversation c, PendingAction a) {
        UUID appointmentId = UUID.fromString(a.payload().path("appointmentId").asText());
        if (a.status() == Status.EXECUTED) {
            return new ActionOutcome(a.id(), Status.EXECUTED.name(), "Agendamento cancelado.", null, null);
        }
        try {
            AppointmentView view = appointments.cancel(user, appointmentId, "Cancelado pelo cliente via assistente", Source.AI_ASSISTANT);
            if (actions.markExecuted(a.id(), appointmentId)) {
                conversations.appendEvent(c.id(), "O cliente CONFIRMOU a proposta " + a.id() + ". Resultado: agendamento "
                        + appointmentId + " cancelado.");
            }
            return new ActionOutcome(a.id(), Status.EXECUTED.name(), "Agendamento cancelado.", view, null);
        } catch (ApiException e) {
            actions.resolve(a.id(), Status.FAILED, null);
            conversations.appendEvent(c.id(), "O cancelamento da proposta " + a.id() + " falhou: " + e.getMessage());
            return new ActionOutcome(a.id(), Status.FAILED.name(), e.getMessage(), null, null);
        }
    }

    // ---------------------------------------------------------------- helpers

    private PendingAction load(AuthUser user, UUID conversationId, UUID actionId) {
        return actions.findForUpdate(actionId, conversationId, user.id())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Ação não encontrada."));
    }

    private void requirePending(PendingAction a) {
        if (a.status() != Status.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "ACTION_NOT_PENDING",
                    "Esta proposta não está mais disponível. Peça uma nova ao assistente.");
        }
        if (!a.expiresAt().isAfter(clock.instant())) {
            actions.resolve(a.id(), Status.EXPIRED, null);
            throw new ApiException(HttpStatus.CONFLICT, "ACTION_EXPIRED",
                    "Esta proposta expirou. Peça ao assistente para verificar o horário novamente.");
        }
    }
}
