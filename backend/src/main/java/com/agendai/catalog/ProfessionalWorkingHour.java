package com.agendai.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalTime;
import java.util.UUID;

/** Expediente do profissional (hora local). Intervalos são as lacunas entre faixas do mesmo dia. */
@Entity
@Table(name = "professional_working_hours")
public class ProfessionalWorkingHour {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "business_id", nullable = false, updatable = false)
    private UUID businessId;

    @Column(name = "professional_id", nullable = false, updatable = false)
    private UUID professionalId;

    @Column(name = "day_of_week", nullable = false)
    private short dayOfWeek;

    @Column(name = "starts_at", nullable = false)
    private LocalTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private LocalTime endsAt;

    protected ProfessionalWorkingHour() {}

    public ProfessionalWorkingHour(UUID businessId, UUID professionalId, int dayOfWeek, LocalTime startsAt, LocalTime endsAt) {
        this.businessId = businessId;
        this.professionalId = professionalId;
        this.dayOfWeek = (short) dayOfWeek;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
    }

    public UUID getProfessionalId() { return professionalId; }
    public int getDayOfWeek() { return dayOfWeek; }
    public LocalTime getStartsAt() { return startsAt; }
    public LocalTime getEndsAt() { return endsAt; }
}
