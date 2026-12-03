package com.agendai.scheduling;

import com.agendai.business.BusinessEnums.Status;
import com.agendai.business.BusinessRepository;
import com.agendai.business.access.BusinessAccess;
import com.agendai.common.text.Slugs;
import com.agendai.common.web.ClientInfo;
import com.agendai.scheduling.availability.AvailabilityService;
import com.agendai.scheduling.availability.AvailabilityService.DayAvailability;
import com.agendai.scheduling.availability.AvailabilityService.Slot;
import com.agendai.security.AuthProperties;
import com.agendai.security.ratelimit.RateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Disponibilidade (pública)")
@RestController
@RequestMapping("/api/v1/public/businesses/{slug}/availability")
public class AvailabilityController {

    private final AvailabilityService availability;
    private final BusinessRepository businesses;
    private final RateLimiter rateLimiter;
    private final AuthProperties props;

    public AvailabilityController(AvailabilityService availability, BusinessRepository businesses,
                                  RateLimiter rateLimiter, AuthProperties props) {
        this.availability = availability;
        this.businesses = businesses;
        this.rateLimiter = rateLimiter;
        this.props = props;
    }

    @Operation(summary = "Horários disponíveis em um dia (sem professionalId = todos os profissionais aptos)")
    @GetMapping
    public DayAvailability day(@PathVariable String slug, @RequestParam UUID serviceId,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                               @RequestParam(required = false) UUID professionalId, HttpServletRequest http) {
        rateLimiter.check("public:ip:" + ClientInfo.ip(http), props.rateLimit().publicPerIp());
        return availability.forDay(businessId(slug), serviceId, professionalId, date);
    }

    @Operation(summary = "Próximos horários disponíveis (até 10, buscando no máximo 31 dias)")
    @GetMapping("/next")
    public List<Slot> next(@PathVariable String slug, @RequestParam UUID serviceId,
                           @RequestParam(required = false) UUID professionalId,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                           @RequestParam(defaultValue = "5") int limit, HttpServletRequest http) {
        rateLimiter.check("public:ip:" + ClientInfo.ip(http), props.rateLimit().publicPerIp());
        UUID id = businessId(slug);
        return availability.nextAvailable(id, serviceId, professionalId, from == null ? LocalDate.MIN.plusDays(1) : from,
                Math.max(1, Math.min(limit, 10)));
    }

    private UUID businessId(String slug) {
        if (slug.length() > 60 || !slug.toLowerCase().matches(Slugs.PATTERN)) {
            throw BusinessAccess.notFound();
        }
        return businesses.findBySlugAndStatus(slug.toLowerCase(), Status.ACTIVE)
                .orElseThrow(BusinessAccess::notFound).getId();
    }
}
