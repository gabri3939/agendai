package com.agendai.scheduling;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Registro imutável de cada mudança em um agendamento (o banco só permite INSERT). */
@Entity
@Immutable
@Table(name = "appointment_history")
public class AppointmentHistory {

    public enum Action { CREATED, CONFIRMED, CANCELLED, RESCHEDULED, COMPLETED, NO_SHOW }

    public enum Source { WEB, AI_ASSISTANT, SYSTEM }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "appointment_id", nullable = false)
    private UUID appointmentId;

    @Column(name = "business_id", nullable = false)
    private UUID businessId;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "actor_source", nullable = false, length = 20)
    private String actorSource;

    @Column(nullable = false, length = 30)
    private String action;

    @Column(name = "from_status", length = 20)
    private String fromStatus;

    @Column(name = "to_status", length = 20)
    private String toStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> details;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AppointmentHistory() {}

    public AppointmentHistory(Appointment a, UUID actorUserId, Source source, Action action,
                              Appointment.Status from, Map<String, Object> details, Instant now) {
        this.appointmentId = a.getId();
        this.businessId = a.getBusinessId();
        this.actorUserId = actorUserId;
        this.actorSource = source.name();
        this.action = action.name();
        this.fromStatus = from == null ? null : from.name();
        this.toStatus = a.getStatus().name();
        this.details = details;
        this.createdAt = now;
    }

    public String getAction() { return action; }
    public String getActorSource() { return actorSource; }
    public UUID getActorUserId() { return actorUserId; }
    public String getFromStatus() { return fromStatus; }
    public String getToStatus() { return toStatus; }
    public Map<String, Object> getDetails() { return details; }
    public Instant getCreatedAt() { return createdAt; }
}
