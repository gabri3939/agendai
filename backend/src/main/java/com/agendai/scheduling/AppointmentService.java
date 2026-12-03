package com.agendai.scheduling;

import com.agendai.business.BusinessEnums.MemberRole;
import com.agendai.business.BusinessMember;
import com.agendai.business.BusinessMemberRepository;
import com.agendai.business.BusinessSettings;
import com.agendai.business.BusinessSettingsRepository;
import com.agendai.catalog.Professional;
import com.agendai.catalog.ProfessionalRepository;
import com.agendai.common.error.ApiException;
import com.agendai.common.idempotency.IdempotencyService;
import com.agendai.scheduling.AppointmentHistory.Action;
import com.agendai.scheduling.AppointmentHistory.Source;
import com.agendai.scheduling.availability.AvailabilityService;
import com.agendai.scheduling.availability.AvailabilityService.BookingContext;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentView;
import com.agendai.scheduling.dto.SchedulingDtos.BookingRequest;
import com.agendai.scheduling.dto.SchedulingDtos.RescheduleRequest;
import com.agendai.security.AuthUser;
import com.agendai.security.audit.AuditTrail;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reserva, cancelamento e remarcação. Estratégia contra conflitos (ADR-0001):
 *
 *  1. transação + SELECT ... FOR UPDATE na linha do profissional: reservas
 *     concorrentes para o mesmo profissional são serializadas;
 *  2. com a trava obtida, a disponibilidade é REVALIDADA com a mesma regra
 *     usada na consulta (SlotCalculator), lendo os dados já confirmados;
 *  3. a restrição de exclusão do PostgreSQL é a garantia final (SQLSTATE 23P01);
 *  4. Idempotency-Key evita duplicação por reenvio da mesma requisição.
 */
@Service
public class AppointmentService {

    /** Anti-abuso: reservas futuras ativas por cliente em um mesmo negócio. */
    static final int MAX_ACTIVE_FUTURE_PER_BUSINESS = 5;
    private static final String EXCLUSION_VIOLATION = "23P01";

    private final AppointmentRepository appointments;
    private final AppointmentHistoryRepository history;
    private final ProfessionalRepository professionals;
    private final BusinessMemberRepository members;
    private final BusinessSettingsRepository settings;
    private final AvailabilityService availability;
    private final IdempotencyService idempotency;
    private final AppointmentViews views;
    private final AuditTrail audit;
    private final Clock clock;

    public AppointmentService(AppointmentRepository appointments, AppointmentHistoryRepository history,
                              ProfessionalRepository professionals, BusinessMemberRepository members,
                              BusinessSettingsRepository settings, AvailabilityService availability,
                              IdempotencyService idempotency, AppointmentViews views, AuditTrail audit, Clock clock) {
        this.appointments = appointments;
        this.history = history;
        this.professionals = professionals;
        this.members = members;
        this.settings = settings;
        this.availability = availability;
        this.idempotency = idempotency;
        this.views = views;
        this.audit = audit;
        this.clock = clock;
    }

    public record BookingResult(AppointmentView appointment, boolean replayed) {}

    // ------------------------------------------------------------- reserva

    @Transactional
    public BookingResult book(AuthUser user, BookingRequest req, String idempotencyKey, Source source) {
        Optional<IdempotencyService.Stored> replay = idempotency.begin(user.id(), idempotencyKey, "BOOK", req);
        if (replay.isPresent()) {
            return new BookingResult(idempotency.read(replay.get(), AppointmentView.class), true);
        }

        BookingContext ctx = availability.context(req.businessId(), req.serviceId());
        Instant now = clock.instant();
        Instant start = req.startsAt().toInstant();
        if (!start.isAfter(now)) {
            throw new SlotUnavailableException();
        }
        if (appointments.countActiveFutureOfCustomer(user.id(), ctx.business().getId(), now) >= MAX_ACTIVE_FUTURE_PER_BUSINESS) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BOOKING_LIMIT",
                    "Você já tem " + MAX_ACTIVE_FUTURE_PER_BUSINESS + " agendamentos futuros neste negócio.");
        }
        LocalDate date = start.atZone(ctx.zone()).toLocalDate();

        // Candidatos em ordem determinística: as travas são obtidas sempre na mesma ordem.
        Professional chosen = null;
        for (Professional candidate : availability.candidates(ctx, req.professionalId())) {
            lock(candidate);
            if (availability.startsFor(ctx, candidate.getId(), date, null).contains(start)) {
                chosen = candidate;
                break;
            }
        }
        if (chosen == null) {
            throw new SlotUnavailableException();
        }

        Appointment appointment = new Appointment(ctx.business().getId(), chosen.getId(), ctx.service(), user.id(),
                start, blankToNull(req.notes()), now);
        persist(appointment);
        history.save(new AppointmentHistory(appointment, user.id(), source, Action.CREATED, null,
                Map.of("startsAt", start.toString(), "professionalId", chosen.getId().toString()), now));

        AppointmentView view = views.of(appointment);
        idempotency.complete(user.id(), idempotencyKey, 201, view);
        return new BookingResult(view, false);
    }

    // --------------------------------------------------------- cancelamento

    @Transactional
    public AppointmentView cancel(AuthUser user, UUID appointmentId, String reason, Source source) {
        Appointment a = appointments.findByIdForUpdate(appointmentId).orElseThrow(AppointmentService::notFound);
        Actor actor = authorize(user, a);
        Instant now = clock.instant();
        requireChangeable(a, now);
        if (actor == Actor.CUSTOMER) {
            requireBeforeDeadline(a, now);
        }
        Appointment.Status from = a.getStatus();
        a.cancel(user.id(), blankToNull(reason), now);
        appointments.flush();
        history.save(new AppointmentHistory(a, user.id(), source, Action.CANCELLED, from,
                Map.of("by", actor.name()), now));
        return views.of(a);
    }

    // ----------------------------------------------------------- remarcação

    @Transactional
    public AppointmentView reschedule(AuthUser user, UUID appointmentId, RescheduleRequest req, Source source) {
        Appointment a = appointments.findByIdForUpdate(appointmentId).orElseThrow(AppointmentService::notFound);
        Actor actor = authorize(user, a);
        Instant now = clock.instant();
        requireChangeable(a, now);
        if (actor == Actor.CUSTOMER) {
            requireBeforeDeadline(a, now);
        }
        BookingContext ctx = availability.context(a.getBusinessId(), a.getServiceId());
        UUID targetId = req.professionalId() != null ? req.professionalId() : a.getProfessionalId();
        Professional target = availability.candidates(ctx, targetId).getFirst();
        Instant start = req.startsAt().toInstant();
        if (!start.isAfter(now)) {
            throw new SlotUnavailableException();
        }

        // Trava os profissionais envolvidos sempre em ordem de id.
        Stream.of(a.getProfessionalId(), target.getId()).distinct().sorted(Comparator.naturalOrder())
                .forEach(id -> professionals.lockByIdAndBusinessId(id, a.getBusinessId()));

        LocalDate date = start.atZone(ctx.zone()).toLocalDate();
        if (!availability.startsFor(ctx, target.getId(), date, a.getId()).contains(start)) {
            throw new SlotUnavailableException();
        }
        Instant fromStart = a.getStartsAt();
        UUID fromPro = a.getProfessionalId();
        a.place(target.getId(), start, now);
        persist(a);
        history.save(new AppointmentHistory(a, user.id(), source, Action.RESCHEDULED, a.getStatus(),
                Map.of("fromStartsAt", fromStart.toString(), "toStartsAt", start.toString(),
                        "fromProfessionalId", fromPro.toString(), "toProfessionalId", target.getId().toString()), now));
        return views.of(a);
    }

    // -------------------------------------------- desfecho (somente equipe)

    @Transactional
    public AppointmentView markOutcome(AuthUser user, UUID businessId, UUID appointmentId, Appointment.Status outcome) {
        Appointment a = appointments.findByIdForUpdate(appointmentId)
                .filter(x -> x.getBusinessId().equals(businessId))
                .orElseThrow(AppointmentService::notFound);
        if (authorize(user, a) == Actor.CUSTOMER) {
            throw notFound(); // o cliente não registra o desfecho do próprio atendimento
        }
        Instant now = clock.instant();
        if (!a.getStatus().isActive() || a.getStartsAt().isAfter(now)) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATUS_TRANSITION",
                    "Só é possível registrar o resultado de atendimentos ativos que já começaram.");
        }
        Appointment.Status from = a.getStatus();
        a.markOutcome(outcome, now);
        appointments.flush();
        history.save(new AppointmentHistory(a, user.id(), Source.WEB,
                outcome == Appointment.Status.COMPLETED ? Action.COMPLETED : Action.NO_SHOW, from, Map.of(), now));
        return views.of(a);
    }

    // ---------------------------------------------------------- autorização

    enum Actor { CUSTOMER, STAFF }

    /**
     * Quem pode agir sobre um agendamento:
     *  - ADMIN do negócio do agendamento;
     *  - o profissional do agendamento (perfil vinculado à conta);
     *  - o cliente dono da reserva.
     * Qualquer outro usuário recebe 404 (não revela que o id existe).
     */
    Actor authorize(AuthUser user, Appointment a) {
        Optional<BusinessMember> m = members.findById(new BusinessMember.Key(a.getBusinessId(), user.id()));
        if (m.isPresent()) {
            if (m.get().getRole() == MemberRole.ADMIN) {
                return Actor.STAFF;
            }
            boolean ownAgenda = professionals.findByIdAndBusinessId(a.getProfessionalId(), a.getBusinessId())
                    .map(p -> p.isOwnedBy(user.id())).orElse(false);
            if (ownAgenda) {
                return Actor.STAFF;
            }
        }
        if (a.getCustomerId().equals(user.id())) {
            return Actor.CUSTOMER;
        }
        audit.accessDenied(user, "appointment", a.getId(), "NOT_OWNER");
        throw notFound();
    }

    // -------------------------------------------------------------- helpers

    private void lock(Professional p) {
        professionals.lockByIdAndBusinessId(p.getId(), p.getBusinessId())
                .filter(Professional::isActive)
                .orElseThrow(SlotUnavailableException::new);
    }

    /** Grava e converte a violação da restrição de exclusão em 409 com mensagem clara. */
    private void persist(Appointment a) {
        try {
            appointments.saveAndFlush(a);
        } catch (DataIntegrityViolationException e) {
            if (EXCLUSION_VIOLATION.equals(sqlState(e))) {
                throw new SlotUnavailableException();
            }
            throw e;
        }
    }

    private void requireChangeable(Appointment a, Instant now) {
        if (!a.getStatus().isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_CHANGEABLE", "Este agendamento não pode mais ser alterado.");
        }
        if (!a.getStartsAt().isAfter(now)) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_CHANGEABLE", "Este atendimento já começou.");
        }
    }

    private void requireBeforeDeadline(Appointment a, Instant now) {
        BusinessSettings s = settings.findById(a.getBusinessId()).orElseThrow(AppointmentService::notFound);
        Instant deadline = a.getStartsAt().minus(Duration.ofMinutes(s.getCancelDeadlineMinutes()));
        if (now.isAfter(deadline)) {
            throw new ApiException(HttpStatus.CONFLICT, "CANCELLATION_DEADLINE",
                    "O prazo para cancelar ou remarcar online terminou (" + s.getCancelDeadlineMinutes()
                            + " minutos antes do horário). Entre em contato com o estabelecimento.");
        }
    }

    private static String sqlState(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                return sql.getSQLState();
            }
        }
        return null;
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Agendamento não encontrado.");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
