package com.agendai.scheduling;

import com.agendai.common.error.ApiException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** O horário pedido não está (ou deixou de estar) disponível. Pode carregar alternativas REAIS. */
public class SlotUnavailableException extends ApiException {

    public record Alternative(OffsetDateTime startsAt, UUID professionalId, String professionalName) {}

    private final List<Alternative> alternatives;

    public SlotUnavailableException() {
        this(List.of());
    }

    public SlotUnavailableException(List<Alternative> alternatives) {
        super(HttpStatus.CONFLICT, "SLOT_UNAVAILABLE",
                "Este horário não está disponível. Escolha outro horário.");
        this.alternatives = List.copyOf(alternatives);
    }

    public List<Alternative> alternatives() {
        return alternatives;
    }
}
