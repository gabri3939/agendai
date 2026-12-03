package com.agendai.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * Serviço oferecido pelo negócio (tabela "services"). Preço e duração são
 * definidos SOMENTE pelo administrador do negócio.
 */
@Entity
@Table(name = "services")
public class ServiceItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "business_id", nullable = false, updatable = false)
    private UUID businessId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 1000)
    private String description;

    @Column(length = 60)
    private String category;

    @Column(name = "price_cents", nullable = false)
    private int priceCents;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(name = "buffer_minutes", nullable = false)
    private int bufferMinutes;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected ServiceItem() {}

    public ServiceItem(UUID businessId, Data data, Instant now) {
        this.businessId = businessId;
        this.createdAt = now;
        update(data, now);
    }

    public record Data(String name, String description, String category, int priceCents, int durationMinutes,
                       int bufferMinutes, boolean active) {}

    public void update(Data d, Instant now) {
        this.name = d.name();
        this.description = d.description();
        this.category = d.category();
        this.priceCents = d.priceCents();
        this.durationMinutes = d.durationMinutes();
        this.bufferMinutes = d.bufferMinutes();
        this.active = d.active();
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getBusinessId() { return businessId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getCategory() { return category; }
    public int getPriceCents() { return priceCents; }
    public int getDurationMinutes() { return durationMinutes; }
    public int getBufferMinutes() { return bufferMinutes; }
    public boolean isActive() { return active; }
}
