package com.agendai.business;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalTime;
import java.util.UUID;

/** Faixa de funcionamento em hora LOCAL do negócio. day_of_week: 1 = segunda ... 7 = domingo. */
@Entity
@Table(name = "business_working_hours")
public class BusinessWorkingHour {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "business_id", nullable = false, updatable = false)
    private UUID businessId;

    @Column(name = "day_of_week", nullable = false)
    private short dayOfWeek;

    @Column(name = "opens_at", nullable = false)
    private LocalTime opensAt;

    @Column(name = "closes_at", nullable = false)
    private LocalTime closesAt;

    protected BusinessWorkingHour() {}

    public BusinessWorkingHour(UUID businessId, int dayOfWeek, LocalTime opensAt, LocalTime closesAt) {
        this.businessId = businessId;
        this.dayOfWeek = (short) dayOfWeek;
        this.opensAt = opensAt;
        this.closesAt = closesAt;
    }

    public int getDayOfWeek() { return dayOfWeek; }
    public LocalTime getOpensAt() { return opensAt; }
    public LocalTime getClosesAt() { return closesAt; }
}
