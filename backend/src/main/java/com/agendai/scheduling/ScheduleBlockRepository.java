package com.agendai.scheduling;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScheduleBlockRepository extends JpaRepository<ScheduleBlock, UUID> {

    @Query("""
        select b from ScheduleBlock b
         where b.professionalId in :professionalIds and b.startsAt < :to and b.endsAt > :from
         order by b.startsAt""")
    List<ScheduleBlock> findOverlapping(@Param("professionalIds") Collection<UUID> professionalIds,
                                        @Param("from") Instant from, @Param("to") Instant to);

    @Query("""
        select b from ScheduleBlock b
         where b.businessId = :businessId
           and (:professionalId is null or b.professionalId = :professionalId)
           and b.startsAt < :to and b.endsAt > :from
         order by b.startsAt""")
    List<ScheduleBlock> findAgenda(@Param("businessId") UUID businessId, @Param("professionalId") UUID professionalId,
                                   @Param("from") Instant from, @Param("to") Instant to);

    Optional<ScheduleBlock> findByIdAndBusinessId(UUID id, UUID businessId);
}
