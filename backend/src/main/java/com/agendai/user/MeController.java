package com.agendai.user;

import com.agendai.common.web.ClientInfo;
import com.agendai.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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

@Tag(name = "Minha conta")
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final UserService users;

    public MeController(UserService users) {
        this.users = users;
    }

    @Operation(summary = "Dados do usuário autenticado e seus vínculos com negócios")
    @GetMapping
    public MeResponse me(@AuthenticationPrincipal AuthUser user) {
        return users.me(user.id());
    }

    @Operation(summary = "Atualiza nome e telefone")
    @PutMapping
    public MeResponse update(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody UserRequests.UpdateProfile req,
                             HttpServletRequest http) {
        return users.updateProfile(user, req, ClientInfo.ip(http));
    }

    @Operation(summary = "Troca a senha (exige a senha atual) e encerra as outras sessões")
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody UserRequests.ChangePassword req,
                               HttpServletRequest http) {
        users.changePassword(user, req, ClientInfo.ip(http));
    }

    @Operation(summary = "Sessões ativas (dispositivos conectados)")
    @GetMapping("/sessions")
    public List<SessionResponse> sessions(@AuthenticationPrincipal AuthUser user) {
        return users.sessions(user);
    }

    @Operation(summary = "Encerra uma sessão específica")
    @DeleteMapping("/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeSession(@AuthenticationPrincipal AuthUser user, @PathVariable UUID sessionId, HttpServletRequest http) {
        users.revokeSession(user, sessionId, ClientInfo.ip(http));
    }
}
