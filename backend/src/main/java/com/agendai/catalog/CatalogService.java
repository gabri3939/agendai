package com.agendai.catalog;

import com.agendai.security.audit.AuditTrail;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.business.access.BusinessAccess;
import com.agendai.business.access.BusinessAccess.Membership;
import com.agendai.catalog.dto.CatalogDtos.ProfessionalInput;
import com.agendai.catalog.dto.CatalogDtos.ProfessionalResponse;
import com.agendai.catalog.dto.CatalogDtos.ServiceInput;
import com.agendai.catalog.dto.CatalogDtos.ServiceResponse;
import com.agendai.catalog.dto.WorkingHourResponse;
import com.agendai.catalog.dto.WorkingHoursInput;
import com.agendai.common.error.ApiException;
import com.agendai.security.AuthUser;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gestão de profissionais e serviços de um negócio.
 *
 * Regras de autorização:
 *  - leitura: qualquer membro do negócio;
 *  - criar/editar serviços (preço, duração): somente ADMIN;
 *  - criar/desativar profissionais: somente ADMIN;
 *  - perfil, expediente e serviços oferecidos de um profissional: ADMIN ou o próprio profissional.
 */
@Service
public class CatalogService {

    static final int MAX_PROFESSIONALS = 100;
    static final int MAX_SERVICES = 200;

    private final ProfessionalRepository professionals;
    private final ProfessionalWorkingHourRepository professionalHours;
    private final ServiceItemRepository services;
    private final ProfessionalServiceLinks links;
    private final BusinessAccess access;
    private final Clock clock;

    private final AuditTrail audit;

    public CatalogService(ProfessionalRepository professionals, ProfessionalWorkingHourRepository professionalHours,
                          ServiceItemRepository services, ProfessionalServiceLinks links, BusinessAccess access,
                          Clock clock, AuditTrail audit) {
        this.audit = audit;
        this.professionals = professionals;
        this.professionalHours = professionalHours;
        this.services = services;
        this.links = links;
        this.access = access;
        this.clock = clock;
    }

    // ------------------------------------------------------- profissionais

    @Transactional(readOnly = true)
    public List<ProfessionalResponse> listProfessionals(AuthUser user, UUID businessId) {
        access.requireMember(user, businessId);
        Map<UUID, List<UUID>> servicesOf = links.servicesByProfessional(businessId);
        return professionals.findByBusinessIdOrderByNameAsc(businessId).stream()
                .map(p -> toResponse(p, servicesOf.getOrDefault(p.getId(), List.of()), user))
                .toList();
    }

    @Transactional
    public ProfessionalResponse createProfessional(AuthUser user, UUID businessId, ProfessionalInput in) {
        access.requireAdmin(user, businessId);
        if (professionals.countByBusinessId(businessId) >= MAX_PROFESSIONALS) {
            throw limit("Limite de " + MAX_PROFESSIONALS + " profissionais atingido.");
        }
        Set<UUID> serviceIds = in.serviceIds() == null ? Set.of() : in.serviceIds();
        requireServicesOfBusiness(businessId, serviceIds);
        Professional p = professionals.saveAndFlush(new Professional(businessId, in.name().strip(),
                blankToNull(in.specialty()), blankToNull(in.bio()), in.active() == null || in.active(), clock.instant()));
        links.replaceServicesOf(businessId, p.getId(), serviceIds);
        audit.admin(SecurityEventType.PROFESSIONAL_CREATED, user, businessId, Map.of("professionalId", p.getId()));
        return toResponse(p, List.copyOf(serviceIds), user);
    }

    @Transactional
    public ProfessionalResponse updateProfessional(AuthUser user, UUID businessId, UUID professionalId,
                                                   ProfessionalInput in) {
        Professional p = loadProfessional(businessId, professionalId);
        Membership m = access.requireAdminOrSelf(user, p);
        boolean active = in.active() == null ? p.isActive() : in.active();
        if (!m.isAdmin() && active != p.isActive()) {
            throw BusinessAccess.forbidden(); // só o administrador altera a disponibilidade
        }
        p.update(in.name().strip(), blankToNull(in.specialty()), blankToNull(in.bio()), active, clock.instant());
        if (in.serviceIds() != null) {
            replaceServices(businessId, p, in.serviceIds());
        }
        professionals.flush();
        audit.admin(SecurityEventType.PROFESSIONAL_UPDATED, user, businessId,
                Map.of("professionalId", p.getId(), "active", p.isActive(), "by", m.isAdmin() ? "ADMIN" : "SELF"));
        return toResponse(p, links.servicesByProfessional(businessId).getOrDefault(p.getId(), List.of()), user);
    }

    /** O profissional (ou o ADMIN) escolhe quais serviços do negócio ele oferece. */
    @Transactional
    public ProfessionalResponse setProfessionalServices(AuthUser user, UUID businessId, UUID professionalId,
                                                        Set<UUID> serviceIds) {
        Professional p = loadProfessional(businessId, professionalId);
        access.requireAdminOrSelf(user, p);
        replaceServices(businessId, p, serviceIds);
        audit.admin(SecurityEventType.PROFESSIONAL_UPDATED, user, businessId,
                Map.of("professionalId", p.getId(), "services", serviceIds.size()));
        return toResponse(p, List.copyOf(serviceIds), user);
    }

    @Transactional(readOnly = true)
    public List<WorkingHourResponse> getProfessionalHours(AuthUser user, UUID businessId, UUID professionalId) {
        access.requireMember(user, businessId);
        loadProfessional(businessId, professionalId);
        return hoursOf(professionalId);
    }

    @Transactional
    public List<WorkingHourResponse> replaceProfessionalHours(AuthUser user, UUID businessId, UUID professionalId,
                                                              WorkingHoursInput in) {
        Professional p = loadProfessional(businessId, professionalId);
        access.requireAdminOrSelf(user, p);
        List<WorkingHoursInput.Range> ranges = in.validated();
        professionalHours.deleteAllOfProfessional(professionalId);
        professionalHours.saveAll(ranges.stream()
                .map(r -> new ProfessionalWorkingHour(businessId, professionalId, r.dayOfWeek(), r.start(), r.end()))
                .toList());
        professionalHours.flush();
        audit.admin(SecurityEventType.PROFESSIONAL_HOURS_UPDATED, user, businessId,
                Map.of("professionalId", professionalId, "ranges", ranges.size()));
        return hoursOf(professionalId);
    }

    public List<WorkingHourResponse> hoursOf(UUID professionalId) {
        return professionalHours.findByProfessionalIdOrderByDayOfWeekAscStartsAtAsc(professionalId).stream()
                .map(h -> new WorkingHourResponse(h.getDayOfWeek(), h.getStartsAt(), h.getEndsAt()))
                .toList();
    }

    // ------------------------------------------------------------ serviços

    @Transactional(readOnly = true)
    public List<ServiceResponse> listServices(AuthUser user, UUID businessId) {
        access.requireMember(user, businessId);
        Map<UUID, List<UUID>> prosOf = links.professionalsByService(businessId);
        return services.findByBusinessIdOrderByNameAsc(businessId).stream()
                .map(s -> toResponse(s, prosOf.getOrDefault(s.getId(), List.of())))
                .toList();
    }

    @Transactional
    public ServiceResponse createService(AuthUser user, UUID businessId, ServiceInput in) {
        access.requireAdmin(user, businessId);
        if (services.countByBusinessId(businessId) >= MAX_SERVICES) {
            throw limit("Limite de " + MAX_SERVICES + " serviços atingido.");
        }
        String name = in.name().strip();
        if (services.existsByBusinessIdAndNameIgnoreCase(businessId, name)) {
            throw duplicateName();
        }
        Set<UUID> pros = in.professionalIds() == null ? Set.of() : in.professionalIds();
        requireProfessionalsOfBusiness(businessId, pros);
        ServiceItem s = services.saveAndFlush(new ServiceItem(businessId, toData(in, true), clock.instant()));
        links.replaceProfessionalsOf(businessId, s.getId(), pros);
        audit.admin(SecurityEventType.SERVICE_CREATED, user, businessId, Map.of("serviceId", s.getId(),
                "priceCents", s.getPriceCents(), "durationMinutes", s.getDurationMinutes()));
        return toResponse(s, List.copyOf(pros));
    }

    @Transactional
    public ServiceResponse updateService(AuthUser user, UUID businessId, UUID serviceId, ServiceInput in) {
        access.requireAdmin(user, businessId);
        ServiceItem s = services.findByIdAndBusinessId(serviceId, businessId).orElseThrow(BusinessAccess::notFound);
        if (services.existsByBusinessIdAndNameIgnoreCaseAndIdNot(businessId, in.name().strip(), serviceId)) {
            throw duplicateName();
        }
        Map<String, Object> before = Map.of("priceCents", s.getPriceCents(), "durationMinutes", s.getDurationMinutes(),
                "bufferMinutes", s.getBufferMinutes(), "active", s.isActive());
        s.update(toData(in, s.isActive()), clock.instant());
        services.flush();
        // Mudança de preço e duração é sensível: o registro guarda o antes e o depois.
        audit.admin(SecurityEventType.SERVICE_UPDATED, user, businessId, Map.of("serviceId", serviceId, "before", before,
                "after", Map.of("priceCents", s.getPriceCents(), "durationMinutes", s.getDurationMinutes(),
                        "bufferMinutes", s.getBufferMinutes(), "active", s.isActive())));
        if (in.professionalIds() != null) {
            requireProfessionalsOfBusiness(businessId, in.professionalIds());
            links.replaceProfessionalsOf(businessId, serviceId, in.professionalIds());
        }
        return toResponse(s, links.professionalsByService(businessId).getOrDefault(serviceId, List.of()));
    }

    // ------------------------------------------------------------- helpers

    private Professional loadProfessional(UUID businessId, UUID professionalId) {
        // Primeiro a busca restrita ao negócio: um id de outro negócio → 404.
        return professionals.findByIdAndBusinessId(professionalId, businessId).orElseThrow(BusinessAccess::notFound);
    }

    private void replaceServices(UUID businessId, Professional p, Set<UUID> serviceIds) {
        requireServicesOfBusiness(businessId, serviceIds);
        links.replaceServicesOf(businessId, p.getId(), serviceIds);
    }

    private void requireServicesOfBusiness(UUID businessId, Set<UUID> ids) {
        if (!ids.isEmpty() && services.countByBusinessIdAndIdIn(businessId, ids) != ids.size()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Serviço não encontrado.");
        }
    }

    private void requireProfessionalsOfBusiness(UUID businessId, Set<UUID> ids) {
        if (!ids.isEmpty() && links.countProfessionalsInBusiness(businessId, ids) != ids.size()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Profissional não encontrado.");
        }
    }

    private static ServiceItem.Data toData(ServiceInput in, boolean currentActive) {
        if (in.durationMinutes() % 5 != 0 || (in.bufferMinutes() != null && in.bufferMinutes() % 5 != 0)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Duração e intervalo devem ser múltiplos de 5 minutos.");
        }
        return new ServiceItem.Data(in.name().strip(), blankToNull(in.description()), blankToNull(in.category()),
                in.priceCents(), in.durationMinutes(), Objects.requireNonNullElse(in.bufferMinutes(), 0),
                in.active() == null ? currentActive : in.active());
    }

    private static ProfessionalResponse toResponse(Professional p, List<UUID> serviceIds, AuthUser viewer) {
        return new ProfessionalResponse(p.getId(), p.getName(), p.getSpecialty(), p.getBio(), p.isActive(),
                p.getUserId() != null, p.isOwnedBy(viewer.id()), serviceIds);
    }

    private static ServiceResponse toResponse(ServiceItem s, List<UUID> professionalIds) {
        return new ServiceResponse(s.getId(), s.getName(), s.getDescription(), s.getCategory(), s.getPriceCents(),
                s.getDurationMinutes(), s.getBufferMinutes(), s.isActive(), professionalIds);
    }

    private static ApiException limit(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "LIMIT_REACHED", message);
    }

    private static ApiException duplicateName() {
        return new ApiException(HttpStatus.CONFLICT, "DUPLICATE_NAME", "Já existe um serviço com este nome.");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
