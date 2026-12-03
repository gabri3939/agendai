package com.agendai.business;

import com.agendai.security.audit.AuditTrail;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.business.BusinessEnums.MemberRole;
import com.agendai.business.access.BusinessAccess;
import com.agendai.business.access.BusinessAccess.Membership;
import com.agendai.business.dto.BusinessDtos.BusinessInput;
import com.agendai.business.dto.BusinessDtos.BusinessResponse;
import com.agendai.business.dto.BusinessDtos.MemberResponse;
import com.agendai.business.dto.BusinessDtos.Settings;
import com.agendai.catalog.Professional;
import com.agendai.catalog.ProfessionalRepository;
import com.agendai.catalog.dto.WorkingHourResponse;
import com.agendai.catalog.dto.WorkingHoursInput;
import com.agendai.common.error.ApiException;
import com.agendai.common.text.Slugs;
import com.agendai.security.AuthUser;
import com.agendai.user.User;
import com.agendai.user.UserRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BusinessService {

    /** Limite anti-abuso de negócios administrados por um mesmo usuário. */
    static final int MAX_BUSINESSES_PER_USER = 5;
    private static final Set<Integer> SLOT_STEPS = Set.of(5, 10, 15, 20, 30, 60);
    private static final String DEFAULT_TIMEZONE = "America/Sao_Paulo";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BusinessRepository businesses;
    private final BusinessSettingsRepository settings;
    private final BusinessWorkingHourRepository hours;
    private final BusinessMemberRepository members;
    private final ProfessionalRepository professionals;
    private final UserRepository users;
    private final BusinessAccess access;
    private final Clock clock;

    private final AuditTrail audit;

    public BusinessService(BusinessRepository businesses, BusinessSettingsRepository settings,
                           BusinessWorkingHourRepository hours, BusinessMemberRepository members,
                           ProfessionalRepository professionals, UserRepository users, BusinessAccess access,
                           Clock clock, AuditTrail audit) {
        this.audit = audit;
        this.businesses = businesses;
        this.settings = settings;
        this.hours = hours;
        this.members = members;
        this.professionals = professionals;
        this.users = users;
        this.access = access;
        this.clock = clock;
    }

    // ---------------------------------------------------------- negócio

    /** Qualquer usuário autenticado pode criar um negócio; ele se torna ADMIN. */
    @Transactional
    public BusinessResponse create(AuthUser user, BusinessInput in) {
        if (members.countByIdUserIdAndRole(user.id(), MemberRole.ADMIN) >= MAX_BUSINESSES_PER_USER) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BUSINESS_LIMIT",
                    "Você atingiu o limite de " + MAX_BUSINESSES_PER_USER + " negócios.");
        }
        Instant now = clock.instant();
        String slug = in.slug() != null ? requireFreeSlug(in.slug()) : generateSlug(in.name());
        Business business = businesses.saveAndFlush(new Business(slug, toData(in), now));
        settings.save(BusinessSettings.defaults(business.getId(), now));
        hours.saveAll(defaultWeek(business.getId()));
        members.save(new BusinessMember(business.getId(), user.id(), MemberRole.ADMIN, now));
        audit.admin(SecurityEventType.BUSINESS_CREATED, user, business.getId(), Map.of("slug", slug));
        return toResponse(business, MemberRole.ADMIN);
    }

    @Transactional(readOnly = true)
    public BusinessResponse get(AuthUser user, UUID businessId) {
        Membership m = access.requireMember(user, businessId);
        return toResponse(load(businessId), m.role());
    }

    @Transactional
    public BusinessResponse update(AuthUser user, UUID businessId, BusinessInput in) {
        Membership m = access.requireAdmin(user, businessId);
        Business business = load(businessId);
        Instant now = clock.instant();
        business.apply(toData(in), now);
        if (in.slug() != null && !in.slug().equalsIgnoreCase(business.getSlug())) {
            business.changeSlug(requireFreeSlug(in.slug()), now);
        }
        if (in.status() != null && in.status() != business.getStatus()) {
            business.changeStatus(in.status(), now);
        }
        audit.admin(SecurityEventType.BUSINESS_UPDATED, user, businessId,
                Map.of("slug", business.getSlug(), "status", business.getStatus().name()));
        return toResponse(business, m.role());
    }

    // ----------------------------------------------------- configurações

    @Transactional(readOnly = true)
    public Settings getSettings(AuthUser user, UUID businessId) {
        access.requireMember(user, businessId);
        return toSettings(settings.findById(businessId).orElseThrow(BusinessAccess::notFound));
    }

    @Transactional
    public Settings updateSettings(AuthUser user, UUID businessId, Settings in) {
        access.requireAdmin(user, businessId);
        if (!SLOT_STEPS.contains(in.slotStepMinutes())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "O intervalo entre horários deve ser 5, 10, 15, 20, 30 ou 60 minutos.");
        }
        BusinessSettings s = settings.findById(businessId).orElseThrow(BusinessAccess::notFound);
        s.update(in.minAdvanceMinutes(), in.maxAdvanceDays(), in.cancelDeadlineMinutes(), in.slotStepMinutes(),
                clock.instant());
        audit.admin(SecurityEventType.BUSINESS_SETTINGS_UPDATED, user, businessId, Map.of(
                "minAdvanceMinutes", in.minAdvanceMinutes(), "maxAdvanceDays", in.maxAdvanceDays(),
                "cancelDeadlineMinutes", in.cancelDeadlineMinutes(), "slotStepMinutes", in.slotStepMinutes()));
        return toSettings(s);
    }

    // ----------------------------------------------------------- horários

    @Transactional(readOnly = true)
    public List<WorkingHourResponse> getHours(AuthUser user, UUID businessId) {
        access.requireMember(user, businessId);
        return hoursOf(businessId);
    }

    @Transactional
    public List<WorkingHourResponse> replaceHours(AuthUser user, UUID businessId, WorkingHoursInput in) {
        access.requireAdmin(user, businessId);
        List<WorkingHoursInput.Range> ranges = in.validated();
        hours.deleteAllOfBusiness(businessId);
        hours.saveAll(ranges.stream()
                .map(r -> new BusinessWorkingHour(businessId, r.dayOfWeek(), r.start(), r.end()))
                .toList());
        hours.flush();
        audit.admin(SecurityEventType.BUSINESS_HOURS_UPDATED, user, businessId, Map.of("ranges", ranges.size()));
        return hoursOf(businessId);
    }

    public List<WorkingHourResponse> hoursOf(UUID businessId) {
        return hours.findByBusinessIdOrderByDayOfWeekAscOpensAtAsc(businessId).stream()
                .map(h -> new WorkingHourResponse(h.getDayOfWeek(), h.getOpensAt(), h.getClosesAt()))
                .toList();
    }

    // ------------------------------------------------------------ membros

    @Transactional(readOnly = true)
    public List<MemberResponse> members(AuthUser user, UUID businessId) {
        access.requireAdmin(user, businessId);
        List<BusinessMember> list = members.findAllOfBusiness(businessId);
        Map<UUID, User> usersById = users.findAllById(list.stream().map(BusinessMember::userId).toList()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<UUID, UUID> professionalByUser = professionals.findByBusinessIdOrderByNameAsc(businessId).stream()
                .filter(p -> p.getUserId() != null)
                .collect(Collectors.toMap(Professional::getUserId, Professional::getId));
        return list.stream().map(m -> {
            User u = usersById.get(m.userId());
            return new MemberResponse(m.userId(), u == null ? null : u.getFullName(), u == null ? null : u.getEmail(),
                    m.getRole(), professionalByUser.get(m.userId()), m.getCreatedAt());
        }).toList();
    }

    /**
     * Remove um membro. O negócio é bloqueado (FOR UPDATE) para que duas
     * remoções simultâneas não deixem o negócio sem nenhum administrador.
     */
    @Transactional
    public void removeMember(AuthUser user, UUID businessId, UUID memberUserId) {
        access.requireAdmin(user, businessId);
        businesses.findByIdForUpdate(businessId).orElseThrow(BusinessAccess::notFound);
        BusinessMember member = members.findById(new BusinessMember.Key(businessId, memberUserId))
                .orElseThrow(BusinessAccess::notFound);
        if (member.getRole() == MemberRole.ADMIN && members.countByIdBusinessIdAndRole(businessId, MemberRole.ADMIN) <= 1) {
            throw new ApiException(HttpStatus.CONFLICT, "LAST_ADMIN", "O negócio precisa de pelo menos um administrador.");
        }
        professionals.findByBusinessIdAndUserId(businessId, memberUserId)
                .ifPresent(p -> p.unlinkUser(clock.instant()));
        members.delete(member);
        audit.admin(SecurityEventType.MEMBER_REMOVED, user, businessId,
                Map.of("memberUserId", memberUserId, "role", member.getRole().name()));
    }

    // ------------------------------------------------------------ helpers

    Business load(UUID businessId) {
        return businesses.findById(businessId).orElseThrow(BusinessAccess::notFound);
    }

    private Business.BusinessData toData(BusinessInput in) {
        String tz = in.timezone() == null || in.timezone().isBlank() ? DEFAULT_TIMEZONE : in.timezone();
        if (!ZoneId.getAvailableZoneIds().contains(tz)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIMEZONE", "Fuso horário inválido.");
        }
        return new Business.BusinessData(in.name().strip(), blankToNull(in.description()), in.category(),
                blankToNull(in.phone()), blankToNull(in.addressStreet()), blankToNull(in.addressNumber()),
                blankToNull(in.addressExtra()), blankToNull(in.district()), blankToNull(in.city()),
                blankToNull(in.state()), blankToNull(in.postalCode()), tz);
    }

    private String requireFreeSlug(String slug) {
        String normalized = slug.toLowerCase();
        if (businesses.existsBySlug(normalized)) {
            throw new ApiException(HttpStatus.CONFLICT, "SLUG_TAKEN", "Este endereço já está em uso. Escolha outro.");
        }
        return normalized;
    }

    private String generateSlug(String name) {
        String base = Slugs.from(name);
        if (!businesses.existsBySlug(base)) {
            return base;
        }
        for (int attempt = 0; attempt < 10; attempt++) {
            String candidate = base + "-" + Integer.toString(1000 + RANDOM.nextInt(9000));
            if (!businesses.existsBySlug(candidate)) {
                return candidate;
            }
        }
        throw new ApiException(HttpStatus.CONFLICT, "SLUG_TAKEN", "Não foi possível gerar um endereço. Informe um.");
    }

    /** Segunda a sexta das 9h às 18h e sábado das 9h às 13h: ponto de partida editável. */
    private static List<BusinessWorkingHour> defaultWeek(UUID businessId) {
        LocalTime nine = LocalTime.of(9, 0);
        List<BusinessWorkingHour> week = new java.util.ArrayList<>();
        for (int day = 1; day <= 5; day++) {
            week.add(new BusinessWorkingHour(businessId, day, nine, LocalTime.of(18, 0)));
        }
        week.add(new BusinessWorkingHour(businessId, 6, nine, LocalTime.of(13, 0)));
        return week;
    }

    private static Settings toSettings(BusinessSettings s) {
        return new Settings(s.getMinAdvanceMinutes(), s.getMaxAdvanceDays(), s.getCancelDeadlineMinutes(),
                s.getSlotStepMinutes());
    }

    static BusinessResponse toResponse(Business b, MemberRole myRole) {
        return new BusinessResponse(b.getId(), b.getSlug(), b.getName(), b.getDescription(), b.getCategory(),
                b.getPhone(), b.getAddressStreet(), b.getAddressNumber(), b.getAddressExtra(), b.getDistrict(),
                b.getCity(), b.getState(), b.getPostalCode(), b.getTimezone(), b.getStatus(), b.getCreatedAt(), myRole);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
