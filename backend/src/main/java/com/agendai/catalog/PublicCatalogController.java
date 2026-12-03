package com.agendai.catalog;

import com.agendai.business.BusinessEnums.Category;
import com.agendai.common.error.ApiException;
import com.agendai.common.text.Slugs;
import com.agendai.common.web.ClientInfo;
import com.agendai.common.web.PageResponse;
import com.agendai.security.AuthProperties;
import com.agendai.security.ratelimit.RateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Vitrine pública")
@RestController
@RequestMapping("/api/v1/public/businesses")
public class PublicCatalogController {

    private final PublicCatalogService catalog;
    private final RateLimiter rateLimiter;
    private final AuthProperties props;

    public PublicCatalogController(PublicCatalogService catalog, RateLimiter rateLimiter, AuthProperties props) {
        this.catalog = catalog;
        this.rateLimiter = rateLimiter;
        this.props = props;
    }

    @Operation(summary = "Busca negócios ativos por nome, cidade e categoria (paginado, máx. 50 por página)")
    @GetMapping
    public PageResponse<PublicCatalogService.BusinessSummary> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) Category category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest http) {
        rateLimiter.check("public:ip:" + ClientInfo.ip(http), props.rateLimit().publicPerIp());
        if ((q != null && q.length() > 100) || (city != null && city.length() > 80)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Termo de busca muito longo.");
        }
        return catalog.search(q, city, category, page, size);
    }

    @Operation(summary = "Página pública do negócio: horários, serviços e profissionais ativos")
    @GetMapping("/{slug}")
    public PublicCatalogService.BusinessDetail bySlug(@PathVariable String slug, HttpServletRequest http) {
        rateLimiter.check("public:ip:" + ClientInfo.ip(http), props.rateLimit().publicPerIp());
        if (slug.length() > 60 || !slug.toLowerCase().matches(Slugs.PATTERN)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Recurso não encontrado.");
        }
        return catalog.bySlug(slug);
    }
}
