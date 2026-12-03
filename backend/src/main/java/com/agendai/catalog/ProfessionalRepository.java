package com.agendai.catalog;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Toda busca de profissional por id é feita JUNTO com o id do negócio já
 * autorizado: um id de outro negócio simplesmente não é encontrado (anti-BOLA).
 */
public interface ProfessionalRepository extends JpaRepository<Professional, UUID> {

    Optional<Professional> findByIdAndBusinessId(UUID id, UUID businessId);

    List<Professional> findByBusinessIdOrderByNameAsc(UUID businessId);

    List<Professional> findByBusinessIdAndActiveTrueOrderByNameAsc(UUID businessId);

    Optional<Professional> findByBusinessIdAndUserId(UUID businessId, UUID userId);

    long countByBusinessId(UUID businessId);
}
