package com.agendai.business.dto;

import com.agendai.auth.dto.AuthRequests;
import com.agendai.business.BusinessEnums.Category;
import com.agendai.business.BusinessEnums.MemberRole;
import com.agendai.business.BusinessEnums.Status;
import com.agendai.common.text.Slugs;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** DTOs de gestão do negócio. Campos como id, status de conta ou papéis nunca são aceitos onde não cabem. */
public final class BusinessDtos {

    private BusinessDtos() {}

    public static final String TEXT_PATTERN = "^[^\\p{Cntrl}<>]*$";

    public record BusinessInput(
            @NotBlank @Size(min = 2, max = 120) @Pattern(regexp = AuthRequests.NAME_PATTERN) String name,
            @Size(max = 2000) String description,
            @NotNull Category category,
            @Pattern(regexp = AuthRequests.PHONE_PATTERN) String phone,
            @Size(max = 160) @Pattern(regexp = TEXT_PATTERN) String addressStreet,
            @Size(max = 20) @Pattern(regexp = TEXT_PATTERN) String addressNumber,
            @Size(max = 80) @Pattern(regexp = TEXT_PATTERN) String addressExtra,
            @Size(max = 80) @Pattern(regexp = TEXT_PATTERN) String district,
            @Size(max = 80) @Pattern(regexp = TEXT_PATTERN) String city,
            @Pattern(regexp = "^[A-Z]{2}$") String state,
            @Pattern(regexp = "^[0-9]{5}-?[0-9]{3}$") String postalCode,
            @Size(max = 64) String timezone,
            @Size(min = 3, max = 60) @Pattern(regexp = Slugs.PATTERN) String slug,
            /** Ignorado na criação (todo negócio nasce ACTIVE). */
            Status status) {}

    public record BusinessResponse(UUID id, String slug, String name, String description, Category category,
                                   String phone, String addressStreet, String addressNumber, String addressExtra,
                                   String district, String city, String state, String postalCode, String timezone,
                                   Status status, Instant createdAt, MemberRole myRole) {}

    public record Settings(
            @NotNull @Min(0) @Max(10080) Integer minAdvanceMinutes,
            @NotNull @Min(1) @Max(365) Integer maxAdvanceDays,
            @NotNull @Min(0) @Max(10080) Integer cancelDeadlineMinutes,
            @NotNull Integer slotStepMinutes) {}

    public record MemberResponse(UUID userId, String fullName, String email, MemberRole role, UUID professionalId,
                                 Instant since) {}

    public record InvitationInput(
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull MemberRole role,
            UUID professionalId) {}

    public record InvitationResponse(UUID id, String email, MemberRole role, UUID professionalId, Instant expiresAt,
                                     String status) {}

    public record AcceptInvitation(@NotBlank @Pattern(regexp = com.agendai.security.SecureTokens.FORMAT) String token) {}

    public record AcceptedInvitation(UUID businessId, String businessName, MemberRole role, UUID professionalId) {}
}
