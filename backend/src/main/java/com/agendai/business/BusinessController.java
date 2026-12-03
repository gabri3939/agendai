package com.agendai.business;

import com.agendai.business.dto.BusinessDtos.AcceptInvitation;
import com.agendai.business.dto.BusinessDtos.AcceptedInvitation;
import com.agendai.business.dto.BusinessDtos.BusinessInput;
import com.agendai.business.dto.BusinessDtos.BusinessResponse;
import com.agendai.business.dto.BusinessDtos.InvitationInput;
import com.agendai.business.dto.BusinessDtos.InvitationResponse;
import com.agendai.business.dto.BusinessDtos.MemberResponse;
import com.agendai.business.dto.BusinessDtos.Settings;
import com.agendai.business.invitation.InvitationService;
import com.agendai.auth.dto.MessageResponse;
import com.agendai.catalog.dto.WorkingHourResponse;
import com.agendai.catalog.dto.WorkingHoursInput;
import com.agendai.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Negócios (gestão)")
@RestController
@RequestMapping("/api/v1")
public class BusinessController {

    private final BusinessService businesses;
    private final InvitationService invitations;

    public BusinessController(BusinessService businesses, InvitationService invitations) {
        this.businesses = businesses;
        this.invitations = invitations;
    }

    @Operation(summary = "Cria um negócio; o criador se torna ADMIN")
    @PostMapping("/businesses")
    @ResponseStatus(HttpStatus.CREATED)
    public BusinessResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody BusinessInput in) {
        return businesses.create(user, in);
    }

    @GetMapping("/businesses/{businessId}")
    public BusinessResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId) {
        return businesses.get(user, businessId);
    }

    @Operation(summary = "Atualiza dados, endereço público (slug) e status (ADMIN)")
    @PutMapping("/businesses/{businessId}")
    public BusinessResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                   @Valid @RequestBody BusinessInput in) {
        return businesses.update(user, businessId, in);
    }

    @GetMapping("/businesses/{businessId}/settings")
    public Settings settings(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId) {
        return businesses.getSettings(user, businessId);
    }

    @Operation(summary = "Regras de agendamento: antecedência mínima/máxima, prazo de cancelamento, passo (ADMIN)")
    @PutMapping("/businesses/{businessId}/settings")
    public Settings updateSettings(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                   @Valid @RequestBody Settings in) {
        return businesses.updateSettings(user, businessId, in);
    }

    @GetMapping("/businesses/{businessId}/working-hours")
    public List<WorkingHourResponse> hours(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId) {
        return businesses.getHours(user, businessId);
    }

    @Operation(summary = "Substitui o horário de funcionamento (ADMIN)")
    @PutMapping("/businesses/{businessId}/working-hours")
    public List<WorkingHourResponse> replaceHours(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                                  @Valid @RequestBody WorkingHoursInput in) {
        return businesses.replaceHours(user, businessId, in);
    }

    @Operation(summary = "Membros do negócio (ADMIN)")
    @GetMapping("/businesses/{businessId}/members")
    public List<MemberResponse> members(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId) {
        return businesses.members(user, businessId);
    }

    @Operation(summary = "Remove um membro (ADMIN). O último administrador não pode ser removido.")
    @DeleteMapping("/businesses/{businessId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                             @PathVariable UUID userId) {
        businesses.removeMember(user, businessId, userId);
    }

    @GetMapping("/businesses/{businessId}/invitations")
    public List<InvitationResponse> invitations(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId) {
        return invitations.list(user, businessId);
    }

    @Operation(summary = "Convida um administrador ou profissional por e-mail (ADMIN). Resposta idêntica para qualquer e-mail.")
    @PostMapping("/businesses/{businessId}/invitations")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public MessageResponse invite(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                  @Valid @RequestBody InvitationInput in) {
        invitations.invite(user, businessId, in);
        return new MessageResponse("Convite enviado.");
    }

    @DeleteMapping("/businesses/{businessId}/invitations/{invitationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeInvitation(@AuthenticationPrincipal AuthUser user, @PathVariable UUID businessId,
                                 @PathVariable UUID invitationId) {
        invitations.revoke(user, businessId, invitationId);
    }

    @Operation(summary = "Aceita um convite (o e-mail da conta precisa ser o convidado)")
    @PostMapping("/invitations/accept")
    public AcceptedInvitation accept(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody AcceptInvitation in) {
        return invitations.accept(user, in.token());
    }
}
