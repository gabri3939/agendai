package com.agendai.scheduling.dto;

import com.agendai.business.dto.BusinessDtos;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class SchedulingDtos {

    private SchedulingDtos() {}

    /**
     * Pedido de reserva. NÃO há campos de preço, duração, status ou cliente:
     * tudo isso é definido pelo servidor (o cliente é o usuário autenticado).
     * professionalId nulo = "primeiro profissional disponível".
     */
    public record BookingRequest(
            @NotNull UUID businessId,
            @NotNull UUID serviceId,
            UUID professionalId,
            @NotNull OffsetDateTime startsAt,
            @Size(max = 500) @Pattern(regexp = BusinessDtos.TEXT_PATTERN) String notes) {}

    public record RescheduleRequest(@NotNull OffsetDateTime startsAt, UUID professionalId) {}

    public record CancelRequest(@Size(max = 300) @Pattern(regexp = BusinessDtos.TEXT_PATTERN) String reason) {}

    public record OutcomeRequest(@NotNull @Pattern(regexp = "COMPLETED|NO_SHOW") String status) {}

    public record BlockRequest(@NotNull OffsetDateTime startsAt, @NotNull OffsetDateTime endsAt,
                               @Size(max = 200) @Pattern(regexp = BusinessDtos.TEXT_PATTERN) String reason) {}

    public record Ref(UUID id, String name) {}

    public record BusinessRef(UUID id, String name, String slug, String timezone) {}

    /** Visão do cliente sobre o próprio agendamento. Horários no fuso do negócio. */
    public record AppointmentView(UUID id, String status, OffsetDateTime startsAt, OffsetDateTime endsAt,
                                  BusinessRef business, Ref service, Ref professional, int priceCents,
                                  int durationMinutes, String notes, boolean cancellable,
                                  OffsetDateTime cancelDeadline, Instant createdAt) {}

    public record HistoryEntry(String action, String fromStatus, String toStatus, String source, Instant at) {}

    public record AppointmentDetail(AppointmentView appointment, List<HistoryEntry> history) {}

    /** Visão da equipe (agenda): inclui dados de contato do cliente. */
    public record AgendaAppointment(UUID id, String status, OffsetDateTime startsAt, OffsetDateTime endsAt,
                                    OffsetDateTime occupiedUntil, Ref professional, String serviceName, int priceCents,
                                    String customerName, String customerPhone, String notes) {}

    public record AgendaBlock(UUID id, Ref professional, OffsetDateTime startsAt, OffsetDateTime endsAt, String reason) {}

    public record Agenda(OffsetDateTime from, OffsetDateTime to, String timezone, List<AgendaAppointment> appointments,
                         List<AgendaBlock> blocks) {}
}
