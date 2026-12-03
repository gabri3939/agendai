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

@Entity
@Table(name = "professionals")
public class Professional {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "business_id", nullable = false, updatable = false)
    private UUID businessId;

    /** Conta vinculada (via convite aceito). Pode ser nula: perfil sem login. */
    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 120)
    private String specialty;

    @Column(length = 1000)
    private String bio;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Professional() {}

    public Professional(UUID businessId, String name, String specialty, String bio, boolean active, Instant now) {
        this.businessId = businessId;
        this.createdAt = now;
        update(name, specialty, bio, active, now);
    }

    public void update(String name, String specialty, String bio, boolean active, Instant now) {
        this.name = name;
        this.specialty = specialty;
        this.bio = bio;
        this.active = active;
        this.updatedAt = now;
    }

    public void linkUser(UUID userId, Instant now) {
        this.userId = userId;
        this.updatedAt = now;
    }

    public void unlinkUser(Instant now) {
        this.userId = null;
        this.updatedAt = now;
    }

    public boolean isOwnedBy(UUID candidateUserId) {
        return userId != null && userId.equals(candidateUserId);
    }

    public UUID getId() { return id; }
    public UUID getBusinessId() { return businessId; }
    public UUID getUserId() { return userId; }
    public String getName() { return name; }
    public String getSpecialty() { return specialty; }
    public String getBio() { return bio; }
    public boolean isActive() { return active; }
}
