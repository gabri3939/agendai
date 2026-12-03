package com.agendai.catalog;

import com.agendai.catalog.dto.CatalogDtos.ProfessionalInput;
import com.agendai.catalog.dto.CatalogDtos.ProfessionalResponse;
import com.agendai.catalog.dto.CatalogDtos.ServiceIds;
import com.agendai.catalog.dto.CatalogDtos.ServiceInput;
import com.agendai.catalog.dto.CatalogDtos.ServiceResponse;
import com.agendai.catalog.dto.WorkingHourResponse;
import com.agendai.catalog.dto.WorkingHoursInput;
import com.agendai.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * O {businessId} da URL NÃO concede acesso: cada operação verifica o vínculo
 * do usuário autenticado com esse negócio (ver BusinessAccess).
 */
@Tag(name = "Catálogo do negócio (gestão)")
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
public class CatalogController {

    private final CatalogService catalog;

    public CatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @Operation(summary = "Lista profissionais (membros do negócio)")
    @GetMapping("/professionals")
    public List<ProfessionalResponse> professionals(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId) {
        return catalog.listProfessionals(user, businessId);
    }

    @Operation(summary = "Cria profissional (ADMIN)")
    @PostMapping("/professionals")
    @ResponseStatus(HttpStatus.CREATED)
    public ProfessionalResponse createProfessional(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                                   @Valid @RequestBody ProfessionalInput in) {
        return catalog.createProfessional(user, businessId, in);
    }

    @Operation(summary = "Atualiza profissional (ADMIN ou o próprio profissional)")
    @PutMapping("/professionals/{professionalId}")
    public ProfessionalResponse updateProfessional(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                                   @PathVariable UUID professionalId,
                                                   @Valid @RequestBody ProfessionalInput in) {
        return catalog.updateProfessional(user, businessId, professionalId, in);
    }

    @Operation(summary = "Define os serviços oferecidos pelo profissional (ADMIN ou o próprio)")
    @PutMapping("/professionals/{professionalId}/services")
    public ProfessionalResponse setServices(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                            @PathVariable UUID professionalId, @Valid @RequestBody ServiceIds in) {
        return catalog.setProfessionalServices(user, businessId, professionalId, in.serviceIds());
    }

    @Operation(summary = "Expediente do profissional")
    @GetMapping("/professionals/{professionalId}/working-hours")
    public List<WorkingHourResponse> professionalHours(@AuthenticationPrincipal AuthUser user,
                                                      @PathVariable UUID businessId, @PathVariable UUID professionalId) {
        return catalog.getProfessionalHours(user, businessId, professionalId);
    }

    @Operation(summary = "Substitui o expediente do profissional (ADMIN ou o próprio)")
    @PutMapping("/professionals/{professionalId}/working-hours")
    public List<WorkingHourResponse> replaceProfessionalHours(@AuthenticationPrincipal AuthUser user,
                                                             @PathVariable UUID businessId,
                                                             @PathVariable UUID professionalId,
                                                             @Valid @RequestBody WorkingHoursInput in) {
        return catalog.replaceProfessionalHours(user, businessId, professionalId, in);
    }

    @Operation(summary = "Lista serviços, inclusive inativos (membros do negócio)")
    @GetMapping("/services")
    public List<ServiceResponse> services(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId) {
        return catalog.listServices(user, businessId);
    }

    @Operation(summary = "Cria serviço com preço e duração (ADMIN)")
    @PostMapping("/services")
    @ResponseStatus(HttpStatus.CREATED)
    public ServiceResponse createService(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                         @Valid @RequestBody ServiceInput in) {
        return catalog.createService(user, businessId, in);
    }

    @Operation(summary = "Atualiza serviço (ADMIN)")
    @PutMapping("/services/{serviceId}")
    public ServiceResponse updateService(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                         @PathVariable UUID serviceId, @Valid @RequestBody ServiceInput in) {
        return catalog.updateService(user, businessId, serviceId, in);
    }
}
