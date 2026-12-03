package com.agendai.business.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.agendai.business.BusinessEnums.MemberRole;
import com.agendai.business.BusinessMember;
import com.agendai.business.BusinessMemberRepository;
import com.agendai.catalog.Professional;
import com.agendai.common.error.ApiException;
import com.agendai.security.AuthUser;
import com.agendai.security.audit.AuditTrail;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

/** Regras da política de acesso por negócio, isoladas do banco (Mockito). */
class BusinessAccessTest {

    private final BusinessMemberRepository members = mock(BusinessMemberRepository.class);
    private final AuditTrail audit = mock(AuditTrail.class);
    private final BusinessAccess access = new BusinessAccess(members, audit);
    private final UUID business = UUID.randomUUID();
    private final AuthUser user = new AuthUser(UUID.randomUUID(), "u@x.com", UUID.randomUUID());

    @BeforeEach
    void noMembershipByDefault() {
        when(members.findById(any())).thenReturn(Optional.empty());
    }

    private void memberAs(MemberRole role) {
        when(members.findById(new BusinessMember.Key(business, user.id())))
                .thenReturn(Optional.of(new BusinessMember(business, user.id(), role, Instant.now())));
    }

    private Professional professionalOwnedBy(UUID owner) {
        Professional p = new Professional(business, "Ana", null, null, true, Instant.now());
        ReflectionTestUtils.setField(p, "id", UUID.randomUUID());
        if (owner != null) {
            p.linkUser(owner, Instant.now());
        }
        return p;
    }

    @Test
    void outsiderGets404SoTheBusinessIsNotRevealed() {
        assertThatThrownBy(() -> access.requireMember(user, business))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND));
        // A tentativa fica registrada para a detecção de sondagem (BOLA).
        verify(audit).accessDenied(user, "business", business, "NOT_MEMBER");
    }

    @Test
    void professionalIsMemberButNotAdmin() {
        memberAs(MemberRole.PROFESSIONAL);
        assertThat(access.requireMember(user, business).role()).isEqualTo(MemberRole.PROFESSIONAL);
        assertThatThrownBy(() -> access.requireAdmin(user, business))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(audit).accessDenied(user, "business", business, "INSUFFICIENT_ROLE");
    }

    @Test
    void professionalMayOnlyEditOwnProfile() {
        memberAs(MemberRole.PROFESSIONAL);
        assertThat(access.requireAdminOrSelf(user, professionalOwnedBy(user.id())).isAdmin()).isFalse();
        assertThatThrownBy(() -> access.requireAdminOrSelf(user, professionalOwnedBy(UUID.randomUUID())))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> access.requireAdminOrSelf(user, professionalOwnedBy(null)))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void adminMayEditAnyProfessionalOfTheBusiness() {
        memberAs(MemberRole.ADMIN);
        assertThat(access.requireAdminOrSelf(user, professionalOwnedBy(UUID.randomUUID())).isAdmin()).isTrue();
        assertThat(access.requireAdmin(user, business).businessId()).isEqualTo(business);
    }
}
