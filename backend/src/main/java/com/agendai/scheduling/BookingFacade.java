package com.agendai.scheduling;

import com.agendai.scheduling.AppointmentHistory.Source;
import com.agendai.scheduling.availability.AvailabilityService;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentView;
import com.agendai.scheduling.dto.SchedulingDtos.BookingRequest;
import com.agendai.scheduling.dto.SchedulingDtos.RescheduleRequest;
import com.agendai.security.AuthUser;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Orquestra reserva/remarcação e, quando o horário não está disponível,
 * calcula ALTERNATIVAS REAIS em uma nova transação de leitura (a transação
 * da reserva já foi desfeita nesse ponto).
 */
@Component
public class BookingFacade {

    static final int ALTERNATIVES = 5;

    private final AppointmentService appointments;
    private final AvailabilityService availability;
    private final AppointmentRepository repository;

    public BookingFacade(AppointmentService appointments, AvailabilityService availability,
                         AppointmentRepository repository) {
        this.appointments = appointments;
        this.availability = availability;
        this.repository = repository;
    }

    public AppointmentService.BookingResult book(AuthUser user, BookingRequest req, String key, Source source) {
        try {
            return appointments.book(user, req, key, source);
        } catch (SlotUnavailableException e) {
            throw withAlternatives(req.businessId(), req.serviceId(), req.professionalId(),
                    req.startsAt().toLocalDate());
        }
    }

    public AppointmentView reschedule(AuthUser user, UUID appointmentId, RescheduleRequest req, Source source) {
        try {
            return appointments.reschedule(user, appointmentId, req, source);
        } catch (SlotUnavailableException e) {
            Appointment a = repository.findById(appointmentId).orElseThrow(AppointmentService::notFound);
            throw withAlternatives(a.getBusinessId(), a.getServiceId(), req.professionalId(),
                    req.startsAt().toLocalDate());
        }
    }

    private SlotUnavailableException withAlternatives(UUID businessId, UUID serviceId, UUID professionalId, LocalDate from) {
        try {
            List<SlotUnavailableException.Alternative> alternatives = availability
                    .nextAvailable(businessId, serviceId, professionalId, from, ALTERNATIVES).stream()
                    .map(s -> new SlotUnavailableException.Alternative(s.startsAt(),
                            s.professionals().getFirst().id(), s.professionals().getFirst().name()))
                    .toList();
            return new SlotUnavailableException(alternatives);
        } catch (RuntimeException ignored) {
            return new SlotUnavailableException();
        }
    }
}
