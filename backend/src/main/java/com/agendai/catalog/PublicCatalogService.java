package com.agendai.catalog;

import com.agendai.business.Business;
import com.agendai.business.BusinessEnums.Category;
import com.agendai.business.BusinessEnums.Status;
import com.agendai.business.BusinessRepository;
import com.agendai.business.BusinessService;
import com.agendai.business.access.BusinessAccess;
import com.agendai.catalog.dto.WorkingHourResponse;
import com.agendai.common.text.LikePatterns;
import com.agendai.common.web.PageResponse;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vitrine pública. Expõe SOMENTE negócios ativos, serviços ativos e
 * profissionais ativos, com campos próprios para o público (sem ids de
 * usuários, e-mails ou dados internos).
 */
@Service
public class PublicCatalogService {

    public static final int MAX_PAGE_SIZE = 50;

    private final BusinessRepository businesses;
    private final BusinessService businessService;
    private final ProfessionalRepository professionals;
    private final ServiceItemRepository services;
    private final ProfessionalServiceLinks links;

    public PublicCatalogService(BusinessRepository businesses, BusinessService businessService,
                                ProfessionalRepository professionals, ServiceItemRepository services,
                                ProfessionalServiceLinks links) {
        this.businesses = businesses;
        this.businessService = businessService;
        this.professionals = professionals;
        this.services = services;
        this.links = links;
    }

    public record BusinessSummary(UUID id, String slug, String name, Category category, String description,
                                  String city, String state) {}

    public record ProfessionalCard(UUID id, String name, String specialty, String bio, List<UUID> serviceIds) {}

    public record ServiceCard(UUID id, String name, String description, String category, int priceCents,
                              int durationMinutes, List<UUID> professionalIds) {}

    public record BusinessDetail(UUID id, String slug, String name, Category category, String description,
                                 String phone, String addressStreet, String addressNumber, String district,
                                 String city, String state, String timezone, List<WorkingHourResponse> workingHours,
                                 List<ServiceCard> services, List<ProfessionalCard> professionals) {}

    @Transactional(readOnly = true)
    public PageResponse<BusinessSummary> search(String query, String city, Category category, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, Math.min(page, 1000)),
                Math.max(1, Math.min(size, MAX_PAGE_SIZE)), Sort.by("name").ascending());
        return PageResponse.of(
                businesses.searchPublic(Status.ACTIVE, LikePatterns.contains(query), LikePatterns.contains(city),
                        category, pageable),
                b -> new BusinessSummary(b.getId(), b.getSlug(), b.getName(), b.getCategory(),
                        abbreviate(b.getDescription(), 240), b.getCity(), b.getState()));
    }

    @Transactional(readOnly = true)
    public BusinessDetail bySlug(String slug) {
        Business b = businesses.findBySlugAndStatus(slug.toLowerCase(), Status.ACTIVE)
                .orElseThrow(BusinessAccess::notFound);
        UUID id = b.getId();

        List<Professional> activePros = professionals.findByBusinessIdAndActiveTrueOrderByNameAsc(id);
        List<ServiceItem> activeServices = services.findByBusinessIdAndActiveTrueOrderByNameAsc(id);
        Set<UUID> activeProIds = activePros.stream().map(Professional::getId).collect(Collectors.toSet());
        Set<UUID> activeServiceIds = activeServices.stream().map(ServiceItem::getId).collect(Collectors.toSet());
        Map<UUID, List<UUID>> prosByService = links.professionalsByService(id);
        Map<UUID, List<UUID>> servicesByPro = links.servicesByProfessional(id);

        List<ServiceCard> serviceCards = activeServices.stream()
                .map(s -> new ServiceCard(s.getId(), s.getName(), s.getDescription(), s.getCategory(),
                        s.getPriceCents(), s.getDurationMinutes(),
                        prosByService.getOrDefault(s.getId(), List.of()).stream().filter(activeProIds::contains).toList()))
                .toList();
        List<ProfessionalCard> proCards = activePros.stream()
                .map(p -> new ProfessionalCard(p.getId(), p.getName(), p.getSpecialty(), p.getBio(),
                        servicesByPro.getOrDefault(p.getId(), List.of()).stream().filter(activeServiceIds::contains).toList()))
                .toList();

        return new BusinessDetail(id, b.getSlug(), b.getName(), b.getCategory(), b.getDescription(), b.getPhone(),
                b.getAddressStreet(), b.getAddressNumber(), b.getDistrict(), b.getCity(), b.getState(),
                b.getTimezone(), businessService.hoursOf(id), serviceCards, proCards);
    }

    private static String abbreviate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max - 1).stripTrailing() + "…";
    }
}
