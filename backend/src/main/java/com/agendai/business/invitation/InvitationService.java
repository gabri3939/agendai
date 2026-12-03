package com.agendai.business.invitation;

import com.agendai.security.audit.AuditTrail;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.business.Business;
import com.agendai.business.BusinessEnums.MemberRole;
import com.agendai.business.BusinessMember;
import com.agendai.business.BusinessMemberRepository;
import com.agendai.business.BusinessRepository;
import com.agendai.business.access.BusinessAccess;
import com.agendai.business.dto.BusinessDtos.AcceptedInvitation;
import com.agendai.business.dto.BusinessDtos.InvitationInput;
import com.agendai.business.dto.BusinessDtos.InvitationResponse;
import com.agendai.catalog.Professional;
import com.agendai.catalog.ProfessionalRepository;
import com.agendai.common.error.ApiException;
import com.agendai.security.AuthUser;
import com.agendai.security.SecureTokens;
import com.agendai.user.EmailNormalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Convites de membros. Garantias:
 *  - o convite é criado e enviado da mesma forma exista ou não uma conta com
 *    o e-mail (não serve para descobrir quem é usuário);
 *  - só pode ser aceito por um usuário AUTENTICADO cujo e-mail verificado seja
 *    o e-mail convidado: um link encaminhado a terceiros não funciona;
 *  - uso único, expiração de 7 dias, revogável pelo administrador.
 */
@Service
public class InvitationService {

    static final Duration TTL = Duration.ofDays(7);
    static final int MAX_INVITES_PER_DAY = 50;

    private final InvitationRepository invitations;
    private final BusinessRepository businesses;
    private final BusinessMemberRepository members;
    private final ProfessionalRepository professionals;
    private final BusinessAccess access;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;

    private final AuditTrail audit;

    public InvitationService(InvitationRepository invitations, BusinessRepository businesses,
                             BusinessMemberRepository members, ProfessionalRepository professionals,
                             BusinessAccess access, ApplicationEventPublisher publisher, Clock clock, AuditTrail audit) {
        this.audit = audit;
        this.invitations = invitations;
        this.businesses = businesses;
        this.members = members;
        this.professionals = professionals;
        this.access = access;
        this.publisher = publisher;
        this.clock = clock;
    }

    public record InvitationCreated(String email, String businessName, MemberRole role, String rawToken) {}

    @Transactional
    public void invite(AuthUser user, UUID businessId, InvitationInput in) {
        access.requireAdmin(user, businessId);
        Instant now = clock.instant();
        if (invitations.countRecent(businessId, now.minus(Duration.ofDays(1))) >= MAX_INVITES_PER_DAY) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Limite diário de convites atingido.");
        }
        if (in.professionalId() != null) {
            if (in.role() != MemberRole.PROFESSIONAL) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "Somente convites de profissional podem ser vinculados a um perfil.");
            }
            Professional p = professionals.findByIdAndBusinessId(in.professionalId(), businessId)
                    .orElseThrow(BusinessAccess::notFound);
            if (p.getUserId() != null) {
                throw new ApiException(HttpStatus.CONFLICT, "PROFESSIONAL_ALREADY_LINKED",
                        "Este profissional já está vinculado a uma conta.");
            }
        }
        Business business = businesses.findById(businessId).orElseThrow(BusinessAccess::notFound);
        String email = EmailNormalizer.normalize(in.email());
        String raw = SecureTokens.generate();
        Invitation saved = invitations.save(new Invitation(businessId, email, in.role(), in.professionalId(),
                SecureTokens.sha256Hex(raw), user.id(), now.plus(TTL), now));
        // Sem o e-mail convidado no registro (dado pessoal de terceiro): só o id e o papel.
        audit.admin(SecurityEventType.INVITATION_SENT, user, businessId,
                Map.of("invitationId", saved.getId(), "role", in.role().name()));
        publisher.publishEvent(new InvitationCreated(email, business.getName(), in.role(), raw));
    }

    @Transactional(readOnly = true)
    public List<InvitationResponse> list(AuthUser user, UUID businessId) {
        access.requireAdmin(user, businessId);
        Instant now = clock.instant();
        return invitations.findAllOfBusiness(businessId).stream()
                .map(i -> new InvitationResponse(i.getId(), i.getEmail(), i.getRole(), i.getProfessionalId(),
                        i.getExpiresAt(), i.status(now)))
                .toList();
    }

    @Transactional
    public void revoke(AuthUser user, UUID businessId, UUID invitationId) {
        access.requireAdmin(user, businessId);
        Invitation inv = invitations.findByIdAndBusinessId(invitationId, businessId)
                .orElseThrow(BusinessAccess::notFound);
        if (inv.isPending(clock.instant())) {
            inv.revoke(clock.instant());
            audit.admin(SecurityEventType.INVITATION_REVOKED, user, businessId, Map.of("invitationId", invitationId));
        }
    }

    @Transactional
    public AcceptedInvitation accept(AuthUser user, String rawToken) {
        Instant now = clock.instant();
        Invitation inv = invitations.findByTokenHashForUpdate(SecureTokens.sha256Hex(rawToken))
                .filter(i -> i.isPending(now))
                // O e-mail da conta precisa ser o convidado. Mesma resposta de token inválido.
                .filter(i -> i.getEmail().equalsIgnoreCase(user.email()))
                .orElseThrow(InvitationService::invalidInvitation);
        Business business = businesses.findById(inv.getBusinessId()).orElseThrow(InvitationService::invalidInvitation);

        BusinessMember.Key key = new BusinessMember.Key(business.getId(), user.id());
        members.findById(key).ifPresentOrElse(
                existing -> existing.promoteTo(inv.getRole()),
                () -> members.save(new BusinessMember(business.getId(), user.id(), inv.getRole(), now)));

        UUID professionalId = null;
        if (inv.getProfessionalId() != null) {
            Professional p = professionals.findByIdAndBusinessId(inv.getProfessionalId(), business.getId())
                    .orElseThrow(InvitationService::invalidInvitation);
            if (p.getUserId() != null && !p.getUserId().equals(user.id())) {
                throw new ApiException(HttpStatus.CONFLICT, "PROFESSIONAL_ALREADY_LINKED",
                        "Este perfil já está vinculado a outra conta.");
            }
            if (professionals.findByBusinessIdAndUserId(business.getId(), user.id())
                    .filter(other -> !other.getId().equals(p.getId())).isPresent()) {
                throw new ApiException(HttpStatus.CONFLICT, "PROFESSIONAL_ALREADY_LINKED",
                        "Sua conta já está vinculada a outro profissional deste negócio.");
            }
            p.linkUser(user.id(), now);
            professionalId = p.getId();
        }
        inv.accept(user.id(), now);
        MemberRole finalRole = members.findById(key).map(BusinessMember::getRole).orElse(inv.getRole());
        // Concessão de permissão: quem ganhou acesso, com qual papel e por qual convite.
        audit.admin(SecurityEventType.PERMISSION_GRANTED, user, business.getId(),
                Map.of("invitationId", inv.getId(), "role", finalRole.name()));
        return new AcceptedInvitation(business.getId(), business.getName(), finalRole, professionalId);
    }

    private static ApiException invalidInvitation() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TOKEN",
                "Convite inválido, expirado ou destinado a outro e-mail.");
    }
}
