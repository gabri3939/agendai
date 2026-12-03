package com.agendai.privacy;

import com.agendai.security.AuthCookies;
import com.agendai.security.AuthUser;
import com.agendai.common.web.ClientInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Privacidade (LGPD)")
@RestController
public class PrivacyController {

    private final PrivacyService privacy;
    private final ContactService contact;
    private final AuthCookies cookies;

    public PrivacyController(PrivacyService privacy, ContactService contact, AuthCookies cookies) {
        this.privacy = privacy;
        this.contact = contact;
        this.cookies = cookies;
    }

    @Operation(summary = "Baixa uma cópia dos dados pessoais da conta (JSON)")
    @GetMapping("/api/v1/me/data-export")
    public ResponseEntity<Map<String, Object>> export(@AuthenticationPrincipal AuthUser user, HttpServletRequest http) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"agendai-meus-dados.json\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(privacy.export(user, ClientInfo.ip(http)));
    }

    @Operation(summary = "Exclui a conta (exige a senha atual) e anonimiza os dados pessoais")
    @PostMapping("/api/v1/me/delete-account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody PrivacyDtos.DeleteAccount req,
                              HttpServletRequest http, HttpServletResponse response) {
        privacy.deleteAccount(user, req, ClientInfo.ip(http));
        cookies.clear(response);
    }

    @Operation(summary = "Canal de contato: dúvidas, suporte e pedidos do titular (público, com CSRF)")
    @PostMapping("/api/v1/contact")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PrivacyDtos.ContactAccepted contact(@AuthenticationPrincipal AuthUser user,
                                               @Valid @RequestBody PrivacyDtos.ContactRequest req, HttpServletRequest http) {
        return contact.send(user, req, ClientInfo.ip(http));
    }
}
