package com.agendai.business;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Regras de agendamento do negócio (antecedência, cancelamento e granularidade dos horários). */
@Entity
@Table(name = "business_settings")
public class BusinessSettings {

    @Id
    @Column(name = "business_id")
    private UUID businessId;

    @Column(name = "min_advance_minutes", nullable = false)
    private int minAdvanceMinutes;

    @Column(name = "max_advance_days", nullable = false)
    private int maxAdvanceDays;

    @Column(name = "cancel_deadline_minutes", nullable = false)
    private int cancelDeadlineMinutes;

    @Column(name = "slot_step_minutes", nullable = false)
    private int slotStepMinutes;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BusinessSettings() {}

    public static BusinessSettings defaults(UUID businessId, Instant now) {
        BusinessSettings s = new BusinessSettings();
        s.businessId = businessId;
        s.minAdvanceMinutes = 60;
        s.maxAdvanceDays = 60;
        s.cancelDeadlineMinutes = 120;
        s.slotStepMinutes = 15;
        s.updatedAt = now;
        return s;
    }

    public void update(int minAdvanceMinutes, int maxAdvanceDays, int cancelDeadlineMinutes, int slotStepMinutes,
                       Instant now) {
        this.minAdvanceMinutes = minAdvanceMinutes;
        this.maxAdvanceDays = maxAdvanceDays;
        this.cancelDeadlineMinutes = cancelDeadlineMinutes;
        this.slotStepMinutes = slotStepMinutes;
        this.updatedAt = now;
    }

    public UUID getBusinessId() { return businessId; }
    public int getMinAdvanceMinutes() { return minAdvanceMinutes; }
    public int getMaxAdvanceDays() { return maxAdvanceDays; }
    public int getCancelDeadlineMinutes() { return cancelDeadlineMinutes; }
    public int getSlotStepMinutes() { return slotStepMinutes; }
}
