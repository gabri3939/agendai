package com.agendai.user;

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

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, columnDefinition = "citext")
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Column(length = 20)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "failed_login_count", nullable = false)
    private int failedLoginCount;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "password_changed_at", nullable = false)
    private Instant passwordChangedAt;

    @Column(name = "terms_accepted_at")
    private Instant termsAcceptedAt;

    @Column(name = "terms_version", length = 20)
    private String termsVersion;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected User() {}

    public User(String email, String passwordHash, String fullName, String phone, Instant now) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.phone = phone;
        this.status = UserStatus.PENDING_VERIFICATION;
        this.passwordChangedAt = now;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /**
     * Registra uma falha de login. A partir de {@code threshold} falhas
     * consecutivas, a conta é bloqueada temporariamente, com duração crescente
     * (1, 5 e 15 minutos). O bloqueio é curto de propósito: um atacante não
     * consegue deixar uma vítima permanentemente sem acesso.
     *
     * @return true se esta falha causou um novo bloqueio
     */
    public boolean registerFailedLogin(Instant now, int threshold) {
        failedLoginCount++;
        updatedAt = now;
        if (failedLoginCount < threshold) {
            return false;
        }
        Duration lock = failedLoginCount >= threshold * 3 ? Duration.ofMinutes(15)
                : failedLoginCount >= threshold * 2 ? Duration.ofMinutes(5)
                : Duration.ofMinutes(1);
        lockedUntil = now.plus(lock);
        return true;
    }

    public void registerSuccessfulLogin(Instant now) {
        if (failedLoginCount != 0 || lockedUntil != null) {
            failedLoginCount = 0;
            lockedUntil = null;
            updatedAt = now;
        }
    }

    public void changePassword(String newHash, Instant now) {
        this.passwordHash = newHash;
        this.passwordChangedAt = now;
        this.failedLoginCount = 0;
        this.lockedUntil = null;
        this.updatedAt = now;
    }

    public void rehashPassword(String newHash) {
        this.passwordHash = newHash;
    }

    public void markEmailVerified(Instant now) {
        if (status == UserStatus.PENDING_VERIFICATION) {
            status = UserStatus.ACTIVE;
            updatedAt = now;
        }
    }

    public void updateProfile(String fullName, String phone, Instant now) {
        this.fullName = fullName;
        this.phone = phone;
        this.updatedAt = now;
    }

    public void acceptTerms(String version, Instant now) {
        this.termsVersion = version;
        this.termsAcceptedAt = now;
    }

    /**
     * Exclusão a pedido do titular (LGPD, art. 18, VI): remove nome, e-mail,
     * telefone e a senha. A linha permanece só para manter a integridade dos
     * registros que outras partes precisam guardar (agendamentos do negócio,
     * trilha de auditoria), sem identificar a pessoa.
     */
    public void anonymize(String unusablePasswordHash, Instant now) {
        this.email = "excluido-" + id + "@agendai.invalid";
        this.fullName = "Conta excluída";
        this.phone = null;
        this.passwordHash = unusablePasswordHash;
        this.status = UserStatus.DELETED;
        this.deletedAt = now;
        this.failedLoginCount = 0;
        this.lockedUntil = null;
        this.updatedAt = now;
    }

    public Instant getTermsAcceptedAt() { return termsAcceptedAt; }
    public String getTermsVersion() { return termsVersion; }
    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getFullName() { return fullName; }
    public String getPhone() { return phone; }
    public UserStatus getStatus() { return status; }
    public int getFailedLoginCount() { return failedLoginCount; }
    public Instant getLockedUntil() { return lockedUntil; }
    public Instant getCreatedAt() { return createdAt; }
}
