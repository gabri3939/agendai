package com.agendai.scheduling;

import com.agendai.scheduling.dto.SchedulingDtos.Agenda;
import com.agendai.scheduling.dto.SchedulingDtos.AgendaBlock;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentView;
import com.agendai.scheduling.dto.SchedulingDtos.BlockRequest;
import com.agendai.scheduling.dto.SchedulingDtos.OutcomeRequest;
import com.agendai.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Agenda (equipe)")
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
public class AgendaController {

    private final AgendaService agenda;
    private final AppointmentService appointments;

    public AgendaController(AgendaService agenda, AppointmentService appointments) {
        this.agenda = agenda;
        this.appointments = appointments;
    }

    @Operation(summary = "Agenda (máx. 31 dias). ADMIN: todos; PROFESSIONAL: somente a própria.")
    @GetMapping("/agenda")
    public Agenda agenda(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
                         @RequestParam(required = false) UUID professionalId) {
        return agenda.agenda(user, businessId, from, to, professionalId);
    }

    @Operation(summary = "Registra o resultado do atendimento: COMPLETED ou NO_SHOW")
    @PostMapping("/appointments/{appointmentId}/outcome")
    public AppointmentView outcome(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                   @PathVariable UUID appointmentId, @Valid @RequestBody OutcomeRequest req) {
        return appointments.markOutcome(user, businessId, appointmentId, Appointment.Status.valueOf(req.status()));
    }

    @Operation(summary = "Bloqueia um período da agenda do profissional (ADMIN ou o próprio)")
    @PostMapping("/professionals/{professionalId}/blocks")
    @ResponseStatus(HttpStatus.CREATED)
    public AgendaBlock createBlock(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                   @PathVariable UUID professionalId, @Valid @RequestBody BlockRequest req) {
        return agenda.createBlock(user, businessId, professionalId, req);
    }

    @DeleteMapping("/blocks/{blockId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBlock(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                            @PathVariable UUID blockId) {
        agenda.deleteBlock(user, businessId, blockId);
    }
}
