package com.agendai.business.access;

import com.agendai.business.BusinessEnums.MemberRole;
import com.agendai.business.BusinessMember;
import com.agendai.business.BusinessMemberRepository;
import com.agendai.catalog.Professional;
import com.agendai.common.error.ApiException;
import com.agendai.security.AuthUser;
import com.agendai.security.audit.AuditTrail;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Política de autorização por negócio (multi-tenant). Cada operação de gestão
 * passa por aqui ANTES de tocar em qualquer dado:
 *
 *  1. identidade: vem do token validado ({@link AuthUser}), nunca do cliente;
 *  2. vínculo: o usuário precisa ser membro do negócio. Não membros recebem
 *     404: a existência do negócio ou recurso não é revelada;
 *  3. papel: membros sem o papel exigido recebem 403;
 *  4. propriedade: um profissional só altera o PRÓPRIO perfil/agenda.
 *
 * Os recursos filhos (profissional, serviço) são então buscados sempre com
 * {@code findByIdAndBusinessId}, de modo que ids de outro negócio não existem.
 */
@Component
public class BusinessAccess {

    private final BusinessMemberRepository members;
    private final AuditTrail audit;

    public BusinessAccess(BusinessMemberRepository members, AuditTrail audit) {
        this.members = members;
        this.audit = audit;
    }

    /** Qualquer membro (ADMIN ou PROFESSIONAL). Tentativas de não membros ficam na auditoria. */
    public Membership requireMember(AuthUser user, UUID businessId) {
        BusinessMember m = members.findById(new BusinessMember.Key(businessId, user.id())).orElse(null);
        if (m == null) {
            audit.accessDenied(user, "business", businessId, "NOT_MEMBER");
            throw notFound();
        }
        return new Membership(businessId, user.id(), m.getRole());
    }

    public Membership requireAdmin(AuthUser user, UUID businessId) {
        Membership m = requireMember(user, businessId);
        if (!m.isAdmin()) {
            audit.accessDenied(user, "business", businessId, "INSUFFICIENT_ROLE");
            throw forbidden();
        }
        return m;
    }

    /** ADMIN do negócio ou o próprio profissional (perfil vinculado à conta). */
    public Membership requireAdminOrSelf(AuthUser user, Professional professional) {
        Membership m = requireMember(user, professional.getBusinessId());
        if (!m.isAdmin() && !professional.isOwnedBy(user.id())) {
            audit.accessDenied(user, "professional", professional.getId(), "NOT_OWNER");
            throw forbidden();
        }
        return m;
    }

    public record Membership(UUID businessId, UUID userId, MemberRole role) {
        public boolean isAdmin() {
            return role == MemberRole.ADMIN;
        }
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Recurso não encontrado.");
    }

    public static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Você não tem permissão para esta operação.");
    }
}
