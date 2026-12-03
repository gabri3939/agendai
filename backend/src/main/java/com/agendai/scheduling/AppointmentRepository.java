package com.agendai.scheduling;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

    /** Agendamentos que ocupam tempo (não cancelados) e intersectam [from, to). */
    @Query("""
        select a from Appointment a
         where a.professionalId in :professionalIds
           and a.status <> com.agendai.scheduling.Appointment.Status.CANCELLED
           and a.startsAt < :to and a.occupiedUntil > :from""")
    List<Appointment> findOccupying(@Param("professionalIds") Collection<UUID> professionalIds,
                                    @Param("from") Instant from, @Param("to") Instant to);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id")
    Optional<Appointment> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
        select count(a) from Appointment a
         where a.customerId = :customerId and a.businessId = :businessId
           and a.status in (com.agendai.scheduling.Appointment.Status.PENDING,
                            com.agendai.scheduling.Appointment.Status.CONFIRMED)
           and a.startsAt > :now""")
    long countActiveFutureOfCustomer(@Param("customerId") UUID customerId, @Param("businessId") UUID businessId,
                                     @Param("now") Instant now);

    @Query("select a from Appointment a where a.customerId = :customerId and a.startsAt >= :now order by a.startsAt asc")
    Page<Appointment> findUpcomingOfCustomer(@Param("customerId") UUID customerId, @Param("now") Instant now, Pageable page);

    @Query("select a from Appointment a where a.customerId = :customerId and a.startsAt < :now order by a.startsAt desc")
    Page<Appointment> findPastOfCustomer(@Param("customerId") UUID customerId, @Param("now") Instant now, Pageable page);

    @Query("""
        select a from Appointment a
         where a.businessId = :businessId
           and (:professionalId is null or a.professionalId = :professionalId)
           and a.startsAt < :to and a.endsAt > :from
         order by a.startsAt asc""")
    List<Appointment> findAgenda(@Param("businessId") UUID businessId, @Param("professionalId") UUID professionalId,
                                 @Param("from") Instant from, @Param("to") Instant to);
}
