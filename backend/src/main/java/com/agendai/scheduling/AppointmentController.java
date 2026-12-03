package com.agendai.scheduling;

import com.agendai.common.web.PageResponse;
import com.agendai.scheduling.AppointmentHistory.Source;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentDetail;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentView;
import com.agendai.scheduling.dto.SchedulingDtos.BookingRequest;
import com.agendai.scheduling.dto.SchedulingDtos.CancelRequest;
import com.agendai.scheduling.dto.SchedulingDtos.RescheduleRequest;
import com.agendai.security.AuthProperties;
import com.agendai.security.AuthUser;
import com.agendai.security.ratelimit.RateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Agendamentos (cliente)")
@RestController
@RequestMapping("/api/v1")
public class AppointmentController {

    private final BookingFacade booking;
    private final AppointmentService appointments;
    private final AgendaService agenda;
    private final RateLimiter rateLimiter;
    private final AuthProperties props;

    public AppointmentController(BookingFacade booking, AppointmentService appointments, AgendaService agenda,
                                 RateLimiter rateLimiter, AuthProperties props) {
        this.booking = booking;
        this.appointments = appointments;
        this.agenda = agenda;
        this.rateLimiter = rateLimiter;
        this.props = props;
    }

    @Operation(summary = "Reserva um horário. Exige o header Idempotency-Key. 409 SLOT_UNAVAILABLE traz alternativas reais.")
    @PostMapping("/appointments")
    public ResponseEntity<AppointmentView> book(@AuthenticationPrincipal AuthUser user,
                                                @RequestHeader(name = "Idempotency-Key", required = false) String key,
                                                @Valid @RequestBody BookingRequest req) {
        rateLimiter.check("book:user:" + user.id(), props.rateLimit().bookingPerUser());
        AppointmentService.BookingResult result = booking.book(user, req, key, Source.WEB);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Idempotent-Replayed", String.valueOf(result.replayed()))
                .body(result.appointment());
    }

    @Operation(summary = "Meus agendamentos (próximos ou anteriores)")
    @GetMapping("/me/appointments")
    public PageResponse<AppointmentView> mine(@AuthenticationPrincipal AuthUser user,
                                              @RequestParam(defaultValue = "upcoming") String scope,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return agenda.mine(user, !"past".equals(scope), page, size);
    }

    @Operation(summary = "Detalhe e histórico (cliente dono ou equipe do negócio)")
    @GetMapping("/appointments/{id}")
    public AppointmentDetail detail(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return agenda.detail(user, id);
    }

    @Operation(summary = "Cancela (cliente: até o prazo do negócio; equipe: até o início)")
    @PostMapping("/appointments/{id}/cancel")
    public AppointmentView cancel(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
                                  @Valid @RequestBody(required = false) CancelRequest req) {
        return appointments.cancel(user, id, req == null ? null : req.reason(), Source.WEB);
    }

    @Operation(summary = "Remarca para outro horário/profissional (mesmas regras de disponibilidade)")
    @PostMapping("/appointments/{id}/reschedule")
    public AppointmentView reschedule(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
                                      @Valid @RequestBody RescheduleRequest req) {
        rateLimiter.check("book:user:" + user.id(), props.rateLimit().bookingPerUser());
        return booking.reschedule(user, id, req, Source.WEB);
    }
}
