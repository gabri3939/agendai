package com.agendai.business;

import com.agendai.business.BusinessEnums.MemberRole;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "business_members")
public class BusinessMember {

    @Embeddable
    public record Key(@Column(name = "business_id") UUID businessId, @Column(name = "user_id") UUID userId)
            implements Serializable {}

    @EmbeddedId
    private Key id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberRole role;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BusinessMember() {}

    public BusinessMember(UUID businessId, UUID userId, MemberRole role, Instant now) {
        this.id = new Key(businessId, userId);
        this.role = role;
        this.createdAt = now;
    }

    public void promoteTo(MemberRole newRole) {
        // Um convite nunca rebaixa: ADMIN permanece ADMIN.
        if (role != MemberRole.ADMIN) {
            role = newRole;
        }
    }

    public UUID businessId() { return id.businessId(); }
    public UUID userId() { return id.userId(); }
    public MemberRole getRole() { return role; }
    public Instant getCreatedAt() { return createdAt; }
}
