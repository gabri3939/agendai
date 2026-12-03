package com.agendai.business.invitation;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvitationRepository extends JpaRepository<Invitation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invitation i where i.tokenHash = :hash")
    Optional<Invitation> findByTokenHashForUpdate(@Param("hash") String hash);

    Optional<Invitation> findByIdAndBusinessId(UUID id, UUID businessId);

    @Query("select i from Invitation i where i.businessId = :businessId order by i.createdAt desc")
    List<Invitation> findAllOfBusiness(@Param("businessId") UUID businessId);

    @Query("select count(i) from Invitation i where i.businessId = :businessId and i.createdAt > :since")
    long countRecent(@Param("businessId") UUID businessId, @Param("since") java.time.Instant since);
}
