package com.agendai.catalog;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ServiceItemRepository extends JpaRepository<ServiceItem, UUID> {

    Optional<ServiceItem> findByIdAndBusinessId(UUID id, UUID businessId);

    List<ServiceItem> findByBusinessIdOrderByNameAsc(UUID businessId);

    List<ServiceItem> findByBusinessIdAndActiveTrueOrderByNameAsc(UUID businessId);

    /** Conta quantos dos ids informados pertencem ao negócio (detecta ids de outros negócios). */
    long countByBusinessIdAndIdIn(UUID businessId, Collection<UUID> ids);

    long countByBusinessId(UUID businessId);

    boolean existsByBusinessIdAndNameIgnoreCaseAndIdNot(UUID businessId, String name, UUID id);

    boolean existsByBusinessIdAndNameIgnoreCase(UUID businessId, String name);
}
