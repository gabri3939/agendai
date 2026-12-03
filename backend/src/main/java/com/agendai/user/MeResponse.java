package com.agendai.user;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Dados do próprio usuário. Nunca inclui hash de senha, contadores ou tokens. */
public record MeResponse(UUID id, String email, String fullName, String phone, Instant createdAt,
                         List<Membership> memberships) {

    /** Vínculo do usuário com um negócio (papel por negócio). */
    public record Membership(UUID businessId, String businessName, String businessSlug, String role) {}
}
