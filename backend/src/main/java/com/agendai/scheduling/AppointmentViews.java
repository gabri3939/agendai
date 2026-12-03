package com.agendai.scheduling;

import com.agendai.business.Business;
import com.agendai.business.BusinessRepository;
import com.agendai.business.BusinessSettingsRepository;
import com.agendai.catalog.Professional;
import com.agendai.catalog.ProfessionalRepository;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentView;
import com.agendai.scheduling.dto.SchedulingDtos.BusinessRef;
import com.agendai.scheduling.dto.SchedulingDtos.Ref;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Monta as visões de agendamento (nomes, fuso do negócio, prazo de cancelamento). */
@Component
public class AppointmentViews {

    private final BusinessRepository businesses;
    private final BusinessSettingsRepository settings;
    private final ProfessionalRepository professionals;
    private final Clock clock;

    public AppointmentViews(BusinessRepository businesses, BusinessSettingsRepository settings,
                            ProfessionalRepository professionals, Clock clock) {
        this.businesses = businesses;
        this.settings = settings;
        this.professionals = professionals;
        this.clock = clock;
    }

    public AppointmentView of(Appointment a) {
        return of(List.of(a)).getFirst();
    }

    public List<AppointmentView> of(Collection<Appointment> list) {
        Map<UUID, Business> bs = businesses.findAllById(list.stream().map(Appointment::getBusinessId).distinct().toList())
                .stream().collect(Collectors.toMap(Business::getId, Function.identity()));
        Map<UUID, Integer> deadlines = settings.findAllById(bs.keySet()).stream()
                .collect(Collectors.toMap(s -> s.getBusinessId(), s -> s.getCancelDeadlineMinutes()));
        Map<UUID, String> pros = professionals.findAllById(list.stream().map(Appointment::getProfessionalId).distinct().toList())
                .stream().collect(Collectors.toMap(Professional::getId, Professional::getName));
        Instant now = clock.instant();
        return list.stream().map(a -> {
            Business b = bs.get(a.getBusinessId());
            ZoneId zone = b.zoneId();
            Instant deadline = a.getStartsAt().minus(Duration.ofMinutes(deadlines.getOrDefault(b.getId(), 0)));
            boolean cancellable = a.getStatus().isActive() && now.isBefore(deadline);
            return new AppointmentView(a.getId(), a.getStatus().name(), a.getStartsAt().atZone(zone).toOffsetDateTime(),
                    a.getEndsAt().atZone(zone).toOffsetDateTime(),
                    new BusinessRef(b.getId(), b.getName(), b.getSlug(), b.getTimezone()),
                    new Ref(a.getServiceId(), a.getServiceName()),
                    new Ref(a.getProfessionalId(), pros.get(a.getProfessionalId())),
                    a.getPriceCents(), a.getDurationMinutes(), a.getCustomerNotes(), cancellable,
                    deadline.atZone(zone).toOffsetDateTime(), a.getCreatedAt());
        }).toList();
    }
}
