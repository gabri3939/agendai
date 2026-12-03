package com.agendai.scheduling.availability;

import com.agendai.business.Business;
import com.agendai.business.BusinessEnums.Status;
import com.agendai.business.BusinessRepository;
import com.agendai.business.BusinessSettings;
import com.agendai.business.BusinessSettingsRepository;
import com.agendai.business.BusinessWorkingHourRepository;
import com.agendai.business.access.BusinessAccess;
import com.agendai.catalog.Professional;
import com.agendai.catalog.ProfessionalRepository;
import com.agendai.catalog.ProfessionalServiceLinks;
import com.agendai.catalog.ProfessionalWorkingHourRepository;
import com.agendai.catalog.ServiceItem;
import com.agendai.catalog.ServiceItemRepository;
import com.agendai.common.error.ApiException;
import com.agendai.scheduling.AppointmentRepository;
import com.agendai.scheduling.ScheduleBlockRepository;
import com.agendai.scheduling.availability.SlotCalculator.Busy;
import com.agendai.scheduling.availability.SlotCalculator.TimeRange;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Disponibilidade REAL calculada no backend a partir do banco: funcionamento,
 * expediente, duração + buffer do serviço, agendamentos ativos, bloqueios,
 * antecedências e fuso horário do negócio.
 *
 * Consultar a disponibilidade NÃO reserva nada: a reserva revalida tudo,
 * dentro de uma transação e com o profissional travado.
 */
@Service
public class AvailabilityService {

    public static final int MAX_SEARCH_DAYS = 31;

    private final BusinessRepository businesses;
    private final BusinessSettingsRepository settings;
    private final BusinessWorkingHourRepository businessHours;
    private final ProfessionalRepository professionals;
    private final ProfessionalWorkingHourRepository professionalHours;
    private final ServiceItemRepository services;
    private final ProfessionalServiceLinks links;
    private final AppointmentRepository appointments;
    private final ScheduleBlockRepository blocks;
    private final Clock clock;

    public AvailabilityService(BusinessRepository businesses, BusinessSettingsRepository settings,
                               BusinessWorkingHourRepository businessHours, ProfessionalRepository professionals,
                               ProfessionalWorkingHourRepository professionalHours, ServiceItemRepository services,
                               ProfessionalServiceLinks links, AppointmentRepository appointments,
                               ScheduleBlockRepository blocks, Clock clock) {
        this.businesses = businesses;
        this.settings = settings;
        this.businessHours = businessHours;
        this.professionals = professionals;
        this.professionalHours = professionalHours;
        this.services = services;
        this.links = links;
        this.appointments = appointments;
        this.blocks = blocks;
        this.clock = clock;
    }

    /** Dados do negócio e do serviço necessários para calcular/validar horários. */
    public record BookingContext(Business business, BusinessSettings settings, ServiceItem service) {
        public ZoneId zone() {
            return business.zoneId();
        }
    }

    public record ProfessionalRef(UUID id, String name) {}

    public record Slot(OffsetDateTime startsAt, List<ProfessionalRef> professionals) {}

    public record DayAvailability(LocalDate date, String timezone, UUID serviceId, int durationMinutes,
                                  List<Slot> slots) {}

    // ------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public DayAvailability forDay(UUID businessId, UUID serviceId, UUID professionalId, LocalDate date) {
        BookingContext ctx = context(businessId, serviceId);
        List<Professional> candidates = candidates(ctx, professionalId);
        return new DayAvailability(date, ctx.business().getTimezone(), serviceId,
                ctx.service().getDurationMinutes(), merge(ctx, candidates, date, null));
    }

    /** Próximos horários disponíveis a partir de uma data (até MAX_SEARCH_DAYS dias). */
    @Transactional(readOnly = true)
    public List<Slot> nextAvailable(UUID businessId, UUID serviceId, UUID professionalId, LocalDate from, int limit) {
        BookingContext ctx = context(businessId, serviceId);
        List<Professional> candidates = candidates(ctx, professionalId);
        List<Slot> found = new ArrayList<>();
        LocalDate today = LocalDate.now(clock.withZone(ctx.zone()));
        LocalDate day = from.isBefore(today) ? today : from;
        LocalDate lastDay = today.plusDays(Math.min(ctx.settings().getMaxAdvanceDays(), MAX_SEARCH_DAYS));
        while (!day.isAfter(lastDay) && found.size() < limit) {
            for (Slot s : merge(ctx, candidates, day, null)) {
                if (found.size() >= limit) {
                    break;
                }
                found.add(s);
            }
            day = day.plusDays(1);
        }
        return found;
    }

    // ------------------------------------------------- usado pela reserva

    /** Carrega e valida negócio ativo + serviço ativo do negócio. */
    public BookingContext context(UUID businessId, UUID serviceId) {
        Business business = businesses.findById(businessId)
                .filter(b -> b.getStatus() == Status.ACTIVE)
                .orElseThrow(BusinessAccess::notFound);
        ServiceItem service = services.findByIdAndBusinessId(serviceId, businessId)
                .filter(ServiceItem::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Serviço não encontrado."));
        BusinessSettings s = settings.findById(businessId).orElseThrow(BusinessAccess::notFound);
        return new BookingContext(business, s, service);
    }

    /**
     * Profissionais aptos: ativos, do negócio e que oferecem o serviço.
     * Com professionalId informado, valida e devolve só ele. Ordem determinística (id),
     * usada também para travar linhas sempre na mesma ordem (evita deadlocks).
     */
    public List<Professional> candidates(BookingContext ctx, UUID professionalId) {
        UUID businessId = ctx.business().getId();
        UUID serviceId = ctx.service().getId();
        if (professionalId != null) {
            Professional p = professionals.findByIdAndBusinessId(professionalId, businessId)
                    .filter(Professional::isActive)
                    .filter(x -> links.offers(x.getId(), serviceId))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                            "Profissional não encontrado para este serviço."));
            return List.of(p);
        }
        List<UUID> offering = links.professionalsByService(businessId).getOrDefault(serviceId, List.of());
        return professionals.findByBusinessIdAndActiveTrueOrderByNameAsc(businessId).stream()
                .filter(p -> offering.contains(p.getId()))
                .sorted(Comparator.comparing(Professional::getId))
                .toList();
    }

    /**
     * Inícios disponíveis de UM profissional em um dia. "ignoreAppointment"
     * desconsidera o próprio agendamento numa remarcação.
     */
    public List<Instant> startsFor(BookingContext ctx, UUID professionalId, LocalDate date, UUID ignoreAppointment) {
        return computeFor(ctx, List.of(professionalId), date, ignoreAppointment).getOrDefault(professionalId, List.of());
    }

    // ------------------------------------------------------------- interno

    private List<Slot> merge(BookingContext ctx, List<Professional> candidates, LocalDate date, UUID ignore) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> names = candidates.stream().collect(Collectors.toMap(Professional::getId, Professional::getName));
        Map<UUID, List<Instant>> perPro = computeFor(ctx, candidates.stream().map(Professional::getId).toList(), date, ignore);
        TreeMap<Instant, List<ProfessionalRef>> byTime = new TreeMap<>();
        perPro.forEach((proId, starts) -> starts.forEach(s ->
                byTime.computeIfAbsent(s, k -> new ArrayList<>()).add(new ProfessionalRef(proId, names.get(proId)))));
        ZoneId zone = ctx.zone();
        return byTime.entrySet().stream()
                .map(e -> new Slot(e.getKey().atZone(zone).toOffsetDateTime(),
                        e.getValue().stream().sorted(Comparator.comparing(ProfessionalRef::name)).toList()))
                .toList();
    }

    private Map<UUID, List<Instant>> computeFor(BookingContext ctx, List<UUID> professionalIds, LocalDate date,
                                                UUID ignoreAppointment) {
        ZoneId zone = ctx.zone();
        int dow = date.getDayOfWeek().getValue();
        Instant dayStart = date.atStartOfDay(zone).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant();
        Instant now = clock.instant();
        Instant earliest = now.plus(Duration.ofMinutes(ctx.settings().getMinAdvanceMinutes()));
        Instant latest = now.plus(Duration.ofDays(ctx.settings().getMaxAdvanceDays()));
        if (dayEnd.isBefore(earliest) || dayStart.isAfter(latest)) {
            return Map.of();
        }

        List<TimeRange> business = businessHours.findByBusinessIdOrderByDayOfWeekAscOpensAtAsc(ctx.business().getId())
                .stream().filter(h -> h.getDayOfWeek() == dow)
                .map(h -> new TimeRange(h.getOpensAt(), h.getClosesAt())).toList();
        if (business.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<Busy>> busy = new java.util.HashMap<>();
        appointments.findOccupying(professionalIds, dayStart, dayEnd).stream()
                .filter(a -> !a.getId().equals(ignoreAppointment))
                .forEach(a -> busy.computeIfAbsent(a.getProfessionalId(), k -> new ArrayList<>())
                        .add(new Busy(a.getStartsAt(), a.getOccupiedUntil())));
        blocks.findOverlapping(professionalIds, dayStart, dayEnd)
                .forEach(b -> busy.computeIfAbsent(b.getProfessionalId(), k -> new ArrayList<>())
                        .add(new Busy(b.getStartsAt(), b.getEndsAt())));

        Map<UUID, List<Instant>> result = new java.util.HashMap<>();
        for (UUID proId : professionalIds) {
            List<TimeRange> pro = professionalHours.findByProfessionalIdOrderByDayOfWeekAscStartsAtAsc(proId).stream()
                    .filter(h -> h.getDayOfWeek() == dow)
                    .map(h -> new TimeRange(h.getStartsAt(), h.getEndsAt())).toList();
            result.put(proId, SlotCalculator.availableStarts(new SlotCalculator.Query(date, zone, business, pro,
                    ctx.service().getDurationMinutes(), ctx.service().getBufferMinutes(),
                    ctx.settings().getSlotStepMinutes(), busy.getOrDefault(proId, List.of()), earliest, latest)));
        }
        return result;
    }
}
