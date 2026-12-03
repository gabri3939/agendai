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

    /**
     * Trava a linha do profissional (SELECT ... FOR UPDATE). Toda operação que
     * ocupa a agenda dele (reserva, remarcação, bloqueio) passa por aqui, o que
     * SERIALIZA as operações concorrentes sobre o mesmo profissional.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query(
            "select p from Professional p where p.id = :id and p.businessId = :businessId")
    Optional<Professional> lockByIdAndBusinessId(@org.springframework.data.repository.query.Param("id") UUID id,
                                                 @org.springframework.data.repository.query.Param("businessId") UUID businessId);

    List<Professional> findByBusinessIdOrderByNameAsc(UUID businessId);

    List<Professional> findByBusinessIdAndActiveTrueOrderByNameAsc(UUID businessId);

    Optional<Professional> findByBusinessIdAndUserId(UUID businessId, UUID userId);

    long countByBusinessId(UUID businessId);
}
