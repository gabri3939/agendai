package com.agendai.catalog;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProfessionalWorkingHourRepository extends JpaRepository<ProfessionalWorkingHour, UUID> {

    List<ProfessionalWorkingHour> findByProfessionalIdOrderByDayOfWeekAscStartsAtAsc(UUID professionalId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ProfessionalWorkingHour h where h.professionalId = :professionalId")
    void deleteAllOfProfessional(@Param("professionalId") UUID professionalId);
}
