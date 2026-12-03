package com.agendai.business;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BusinessWorkingHourRepository extends JpaRepository<BusinessWorkingHour, UUID> {

    List<BusinessWorkingHour> findByBusinessIdOrderByDayOfWeekAscOpensAtAsc(UUID businessId);

    /** DELETE imediato (antes dos INSERTs), para não violar a restrição de sobreposição. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from BusinessWorkingHour h where h.businessId = :businessId")
    void deleteAllOfBusiness(@Param("businessId") UUID businessId);
}
