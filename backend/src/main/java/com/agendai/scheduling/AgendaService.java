package com.agendai.scheduling;

import com.agendai.security.audit.AuditTrail;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.business.Business;
import com.agendai.business.BusinessRepository;
import com.agendai.business.access.BusinessAccess;
import com.agendai.business.access.BusinessAccess.Membership;
import com.agendai.catalog.Professional;
import com.agendai.catalog.ProfessionalRepository;
import com.agendai.common.error.ApiException;
import com.agendai.common.web.PageResponse;
import com.agendai.scheduling.dto.SchedulingDtos.Agenda;
import com.agendai.scheduling.dto.SchedulingDtos.AgendaAppointment;
import com.agendai.scheduling.dto.SchedulingDtos.AgendaBlock;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentDetail;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentView;
import com.agendai.scheduling.dto.SchedulingDtos.BlockRequest;
import com.agendai.scheduling.dto.SchedulingDtos.HistoryEntry;
import com.agendai.scheduling.dto.SchedulingDtos.Ref;
import com.agendai.security.AuthUser;
import com.agendai.user.User;
import com.agendai.user.UserRepository;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de agendamentos (cliente e equipe) e bloqueios de agenda. */
@Service
public class AgendaService {

    static final Duration MAX_AGENDA_RANGE = Duration.ofDays(31);
    static final Duration MAX_BLOCK = Duration.ofDays(31);

    private final AppointmentRepository appointments;
    private final AppointmentHistoryRepository history;
    private final ScheduleBlockRepository blocks;
    private final ProfessionalRepository professionals;
    private final BusinessRepository businesses;
    private final UserRepository users;
    private final BusinessAccess access;
    private final AppointmentService appointmentService;
    private final AppointmentViews views;
    private final Clock clock;

    private final AuditTrail audit;

    public AgendaService(AppointmentRepository appointments, AppointmentHistoryRepository history,
                         ScheduleBlockRepository blocks, ProfessionalRepository professionals,
                         BusinessRepository businesses, UserRepository users, BusinessAccess access,
                         AppointmentService appointmentService, AppointmentViews views, Clock clock, AuditTrail audit) {
        this.audit = audit;
        this.appointments = appointments;
        this.history = history;
        this.blocks = blocks;
        this.professionals = professionals;
        this.businesses = businesses;
        this.users = users;
        this.access = access;
        this.appointmentService = appointmentService;
        this.views = views;
        this.clock = clock;
    }

    // ----------------------------------------------------------- cliente

    /** Somente os agendamentos do próprio usuário (o id vem do token). */
    @Transactional(readOnly = true)
    public PageResponse<AppointmentView> mine(AuthUser user, boolean upcoming, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 50)));
        Instant now = clock.instant();
        var result = upcoming
                ? appointments.findUpcomingOfCustomer(user.id(), now, pageable)
                : appointments.findPastOfCustomer(user.id(), now, pageable);
        List<AppointmentView> items = views.of(result.getContent());
        return new PageResponse<>(items, result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AppointmentDetail detail(AuthUser user, UUID appointmentId) {
        Appointment a = appointments.findById(appointmentId).orElseThrow(AppointmentService::notFound);
        appointmentService.authorize(user, a); // cliente dono ou equipe; senão 404
        List<HistoryEntry> entries = history.findByAppointmentIdOrderByIdAsc(a.getId()).stream()
                .map(h -> new HistoryEntry(h.getAction(), h.getFromStatus(), h.getToStatus(), h.getActorSource(),
                        h.getCreatedAt()))
                .toList();
        return new AppointmentDetail(views.of(a), entries);
    }

    // ------------------------------------------------------------ equipe

    /**
     * Agenda do negócio. ADMIN vê todos os profissionais; PROFESSIONAL só a
     * própria agenda (pedir a de outro profissional → 403).
     */
    @Transactional(readOnly = true)
    public Agenda agenda(AuthUser user, UUID businessId, OffsetDateTime from, OffsetDateTime to, UUID professionalId) {
        Membership m = access.requireMember(user, businessId);
        UUID effectivePro = professionalId;
        if (!m.isAdmin()) {
            Professional own = professionals.findByBusinessIdAndUserId(businessId, user.id())
                    .orElseThrow(BusinessAccess::forbidden);
            if (professionalId != null && !professionalId.equals(own.getId())) {
                throw BusinessAccess.forbidden();
            }
            effectivePro = own.getId();
        }
        Instant start = from.toInstant();
        Instant end = to.toInstant();
        if (!end.isAfter(start) || Duration.between(start, end).compareTo(MAX_AGENDA_RANGE) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RANGE", "Período inválido (máximo de 31 dias).");
        }
        Business business = businesses.findById(businessId).orElseThrow(BusinessAccess::notFound);
        ZoneId zone = business.zoneId();
        Map<UUID, String> proNames = professionals.findByBusinessIdOrderByNameAsc(businessId).stream()
                .collect(Collectors.toMap(Professional::getId, Professional::getName));

        List<Appointment> list = appointments.findAgenda(businessId, effectivePro, start, end);
        Map<UUID, User> customers = users.findAllById(list.stream().map(Appointment::getCustomerId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
        List<AgendaAppointment> items = list.stream().map(a -> {
            User c = customers.get(a.getCustomerId());
            return new AgendaAppointment(a.getId(), a.getStatus().name(), a.getStartsAt().atZone(zone).toOffsetDateTime(),
                    a.getEndsAt().atZone(zone).toOffsetDateTime(), a.getOccupiedUntil().atZone(zone).toOffsetDateTime(),
                    new Ref(a.getProfessionalId(), proNames.get(a.getProfessionalId())), a.getServiceName(),
                    a.getPriceCents(), c == null ? null : c.getFullName(), c == null ? null : c.getPhone(),
                    a.getCustomerNotes());
        }).toList();
        List<AgendaBlock> blockItems = blocks.findAgenda(businessId, effectivePro, start, end).stream()
                .map(b -> new AgendaBlock(b.getId(), new Ref(b.getProfessionalId(), proNames.get(b.getProfessionalId())),
                        b.getStartsAt().atZone(zone).toOffsetDateTime(), b.getEndsAt().atZone(zone).toOffsetDateTime(),
                        b.getReason()))
                .toList();
        return new Agenda(start.atZone(zone).toOffsetDateTime(), end.atZone(zone).toOffsetDateTime(),
                business.getTimezone(), items, blockItems);
    }

    // ---------------------------------------------------------- bloqueios

    /**
     * Cria bloqueio. Trava o profissional (mesma trava da reserva) e recusa se
     * houver agendamentos ativos no período: a equipe decide o que fazer com eles.
     */
    @Transactional
    public AgendaBlock createBlock(AuthUser user, UUID businessId, UUID professionalId, BlockRequest req) {
        Professional p = professionals.findByIdAndBusinessId(professionalId, businessId)
                .orElseThrow(BusinessAccess::notFound);
        access.requireAdminOrSelf(user, p);
        Instant start = req.startsAt().toInstant();
        Instant end = req.endsAt().toInstant();
        Instant now = clock.instant();
        if (!end.isAfter(start) || Duration.between(start, end).compareTo(MAX_BLOCK) > 0 || !end.isAfter(now)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RANGE",
                    "Período de bloqueio inválido (futuro, até 31 dias).");
        }
        professionals.lockByIdAndBusinessId(professionalId, businessId);
        long conflicts = appointments.findOccupying(List.of(professionalId), start, end).stream()
                .filter(a -> a.getStatus().isActive()).count();
        if (conflicts > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "BLOCK_CONFLICTS_APPOINTMENTS",
                    "Há " + conflicts + " agendamento(s) ativo(s) neste período. Cancele ou remarque antes de bloquear.");
        }
        ScheduleBlock block;
        try {
            block = blocks.saveAndFlush(new ScheduleBlock(businessId, professionalId, start, end,
                    req.reason() == null || req.reason().isBlank() ? null : req.reason().strip(), user.id(), now));
        } catch (DataIntegrityViolationException e) {
            if ("23P01".equals(sqlState(e))) {
                throw new ApiException(HttpStatus.CONFLICT, "BLOCK_OVERLAP", "Já existe um bloqueio neste período.");
            }
            throw e;
        }
        ZoneId zone = businesses.findById(businessId).orElseThrow(BusinessAccess::notFound).zoneId();
        audit.admin(SecurityEventType.SCHEDULE_BLOCK_CREATED, user, businessId,
                Map.of("blockId", block.getId(), "professionalId", p.getId()));
        return new AgendaBlock(block.getId(), new Ref(p.getId(), p.getName()), block.getStartsAt().atZone(zone).toOffsetDateTime(),
                block.getEndsAt().atZone(zone).toOffsetDateTime(), block.getReason());
    }

    @Transactional
    public void deleteBlock(AuthUser user, UUID businessId, UUID blockId) {
        access.requireMember(user, businessId);
        ScheduleBlock block = blocks.findByIdAndBusinessId(blockId, businessId).orElseThrow(BusinessAccess::notFound);
        Professional p = professionals.findByIdAndBusinessId(block.getProfessionalId(), businessId)
                .orElseThrow(BusinessAccess::notFound);
        access.requireAdminOrSelf(user, p);
        blocks.delete(block);
        audit.admin(SecurityEventType.SCHEDULE_BLOCK_DELETED, user, businessId,
                Map.of("blockId", blockId, "professionalId", p.getId()));
    }

    private static String sqlState(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                return sql.getSQLState();
            }
        }
        return null;
    }
}
