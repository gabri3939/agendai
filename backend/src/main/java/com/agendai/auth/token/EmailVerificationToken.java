package com.agendai.auth.token;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "email_verification_tokens")
public class EmailVerificationToken extends OneTimeToken {

    protected EmailVerificationToken() {}

    public EmailVerificationToken(UUID userId, String tokenHash, Instant expiresAt, Instant now) {
        super(userId, tokenHash, expiresAt, now);
    }
}
