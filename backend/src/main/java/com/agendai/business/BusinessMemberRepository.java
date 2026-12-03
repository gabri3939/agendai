package com.agendai.business;

import com.agendai.business.BusinessEnums.MemberRole;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BusinessMemberRepository extends JpaRepository<BusinessMember, BusinessMember.Key> {

    long countByIdBusinessIdAndRole(UUID businessId, MemberRole role);

    long countByIdUserIdAndRole(UUID userId, MemberRole role);

    @Query("select m from BusinessMember m where m.id.businessId = :businessId order by m.createdAt")
    List<BusinessMember> findAllOfBusiness(@Param("businessId") UUID businessId);
}
