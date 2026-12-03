package com.agendai.auth.session;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    /** Bloqueia a linha: duas renovações simultâneas com o mesmo token são serializadas. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RefreshToken r where r.tokenHash = :hash")
    Optional<RefreshToken> findByTokenHashForUpdate(@Param("hash") String hash);

    Optional<RefreshToken> findByTokenHash(String hash);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken r set r.revokedAt = :now where r.familyId = :family and r.revokedAt is null")
    int revokeFamily(@Param("family") UUID family, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        update RefreshToken r set r.revokedAt = :now
         where r.familyId = :family and r.userId = :userId and r.revokedAt is null""")
    int revokeFamilyOfUser(@Param("family") UUID family, @Param("userId") UUID userId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken r set r.revokedAt = :now where r.userId = :userId and r.revokedAt is null")
    int revokeAllOfUser(@Param("userId") UUID userId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        update RefreshToken r set r.revokedAt = :now
         where r.userId = :userId and r.familyId <> :keep and r.revokedAt is null""")
    int revokeAllOfUserExcept(@Param("userId") UUID userId, @Param("keep") UUID keepFamily, @Param("now") Instant now);

    /** Cada sessão ativa tem exatamente um token não revogado. */
    @Query("""
        select r from RefreshToken r
         where r.userId = :userId and r.revokedAt is null and r.expiresAt > :now and r.sessionStartedAt > :cutoff
         order by r.createdAt desc""")
    List<RefreshToken> findActiveSessions(@Param("userId") UUID userId, @Param("now") Instant now,
                                          @Param("cutoff") Instant absoluteCutoff);
}
