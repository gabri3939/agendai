package com.agendai.business;

import com.agendai.business.BusinessEnums.Category;
import com.agendai.business.BusinessEnums.Status;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BusinessRepository extends JpaRepository<Business, UUID> {

    boolean existsBySlug(String slug);

    Optional<Business> findBySlugAndStatus(String slug, Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Business b where b.id = :id")
    Optional<Business> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Busca pública. O padrão já chega com curingas escapados
     * (ver {@code LikePatterns}); nada é concatenado em SQL.
     */
    @Query("""
        select b from Business b
         where b.status = :status
           and (:namePattern is null or lower(b.name) like :namePattern escape '\\')
           and (:cityPattern is null or lower(b.city) like :cityPattern escape '\\')
           and (:category is null or b.category = :category)""")
    Page<Business> searchPublic(@Param("status") Status status,
                                @Param("namePattern") String namePattern,
                                @Param("cityPattern") String cityPattern,
                                @Param("category") Category category,
                                Pageable pageable);
}
