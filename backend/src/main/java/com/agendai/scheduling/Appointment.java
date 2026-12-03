package com.agendai.scheduling;

import com.agendai.catalog.ServiceItem;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Agendamento. Preço, duração e buffer são um SNAPSHOT do serviço no momento
 * da reserva: alterações futuras de preço não afetam reservas existentes e o
 * cliente nunca informa esses valores.
 */
@Entity
@Table(name = "appointments")
public class Appointment {

    public enum Status { PENDING, CONFIRMED, CANCELLED, COMPLETED, NO_SHOW;
        public boolean isActive() {
            return this == PENDING || this == CONFIRMED;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "business_id", nullable = false, updatable = false)
    private UUID businessId;

    @Column(name = "professional_id", nullable = false)
    private UUID professionalId;

    @Column(name = "service_id", nullable = false, updatable = false)
    private UUID serviceId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(name = "occupied_until", nullable = false)
    private Instant occupiedUntil;

    @Column(name = "service_name", nullable = false, length = 120, updatable = false)
    private String serviceName;

    @Column(name = "price_cents", nullable = false, updatable = false)
    private int priceCents;

    @Column(name = "duration_minutes", nullable = false, updatable = false)
    private int durationMinutes;

    @Column(name = "buffer_minutes", nullable = false, updatable = false)
    private int bufferMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(name = "customer_notes", length = 500)
    private String customerNotes;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancel_reason", length = 300)
    private String cancelReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Appointment() {}

    public Appointment(UUID businessId, UUID professionalId, ServiceItem service, UUID customerId, Instant startsAt,
                       String customerNotes, Instant now) {
        this.businessId = businessId;
        this.professionalId = professionalId;
        this.serviceId = service.getId();
        this.customerId = customerId;
        this.serviceName = service.getName();
        this.priceCents = service.getPriceCents();
        this.durationMinutes = service.getDurationMinutes();
        this.bufferMinutes = service.getBufferMinutes();
        this.customerNotes = customerNotes;
        this.status = Status.CONFIRMED;
        this.createdAt = now;
        place(professionalId, startsAt, now);
    }

    /** Define profissional e horário, recalculando fim e período ocupado a partir do snapshot. */
    public void place(UUID professionalId, Instant startsAt, Instant now) {
        this.professionalId = professionalId;
        this.startsAt = startsAt;
        this.endsAt = startsAt.plus(Duration.ofMinutes(durationMinutes));
        this.occupiedUntil = endsAt.plus(Duration.ofMinutes(bufferMinutes));
        this.updatedAt = now;
    }

    public void cancel(UUID byUserId, String reason, Instant now) {
        this.status = Status.CANCELLED;
        this.cancelledAt = now;
        this.cancelledBy = byUserId;
        this.cancelReason = reason;
        this.updatedAt = now;
    }

    public void markOutcome(Status outcome, Instant now) {
        this.status = outcome;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getBusinessId() { return businessId; }
    public UUID getProfessionalId() { return professionalId; }
    public UUID getServiceId() { return serviceId; }
    public UUID getCustomerId() { return customerId; }
    public Instant getStartsAt() { return startsAt; }
    public Instant getEndsAt() { return endsAt; }
    public Instant getOccupiedUntil() { return occupiedUntil; }
    public String getServiceName() { return serviceName; }
    public int getPriceCents() { return priceCents; }
    public int getDurationMinutes() { return durationMinutes; }
    public int getBufferMinutes() { return bufferMinutes; }
    public Status getStatus() { return status; }
    public String getCustomerNotes() { return customerNotes; }
    public Instant getCancelledAt() { return cancelledAt; }
    public String getCancelReason() { return cancelReason; }
    public Instant getCreatedAt() { return createdAt; }
}
