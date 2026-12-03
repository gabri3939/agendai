package com.agendai.catalog.dto;

import com.agendai.auth.dto.AuthRequests;
import com.agendai.business.dto.BusinessDtos;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class CatalogDtos {

    private CatalogDtos() {}

    public record ProfessionalInput(
            @NotBlank @Size(min = 2, max = 120) @Pattern(regexp = AuthRequests.NAME_PATTERN) String name,
            @Size(max = 120) @Pattern(regexp = BusinessDtos.TEXT_PATTERN) String specialty,
            @Size(max = 1000) String bio,
            /** Disponibilidade; somente o administrador altera. null = mantém (ou true na criação). */
            Boolean active,
            /** Serviços oferecidos. null = mantém (ou nenhum na criação). */
            @Size(max = 200) Set<@NotNull UUID> serviceIds) {}

    public record ProfessionalResponse(UUID id, String name, String specialty, String bio, boolean active,
                                       boolean hasAccount, boolean isMe, List<UUID> serviceIds) {}

    public record ServiceIds(@NotNull @Size(max = 200) Set<@NotNull UUID> serviceIds) {}

    /**
     * Preço em centavos e duração em minutos: definidos pelo negócio.
     * Nunca são aceitos de clientes no agendamento.
     */
    public record ServiceInput(
            @NotBlank @Size(min = 2, max = 120) @Pattern(regexp = BusinessDtos.TEXT_PATTERN) String name,
            @Size(max = 1000) String description,
            @Size(max = 60) @Pattern(regexp = BusinessDtos.TEXT_PATTERN) String category,
            @NotNull @Min(0) @Max(10_000_000) Integer priceCents,
            @NotNull @Min(5) @Max(600) Integer durationMinutes,
            @Min(0) @Max(240) Integer bufferMinutes,
            Boolean active,
            @Size(max = 100) Set<@NotNull UUID> professionalIds) {}

    public record ServiceResponse(UUID id, String name, String description, String category, int priceCents,
                                  int durationMinutes, int bufferMinutes, boolean active, List<UUID> professionalIds) {}
}
