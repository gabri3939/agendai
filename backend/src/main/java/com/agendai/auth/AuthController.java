package com.agendai.auth;

import com.agendai.auth.dto.AuthRequests;
import com.agendai.auth.dto.MessageResponse;
import com.agendai.auth.session.SessionService;
import com.agendai.auth.session.SessionService.IssuedSession;
import com.agendai.common.error.ApiException;
import com.agendai.common.web.ClientInfo;
import com.agendai.security.AuthCookies;
import com.agendai.security.AuthUser;
import com.agendai.security.audit.SecurityEventService;
import com.agendai.security.audit.SecurityEventType;
import com.agendai.security.ratelimit.RateLimiter;
import com.agendai.security.AuthProperties;
import com.agendai.user.MeResponse;
import com.agendai.user.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Autenticação")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService auth;
    private final SessionService sessions;
    private final UserService userService;
    private final AuthCookies cookies;
    private final RateLimiter rateLimiter;
    private final AuthProperties props;
    private final SecurityEventService events;

    public AuthController(AuthService auth, SessionService sessions, UserService userService, AuthCookies cookies,
                          RateLimiter rateLimiter, AuthProperties props, SecurityEventService events) {
        this.auth = auth;
        this.sessions = sessions;
        this.userService = userService;
        this.cookies = cookies;
        this.rateLimiter = rateLimiter;
        this.props = props;
        this.events = events;
    }

    @Operation(summary = "Emite o cookie XSRF-TOKEN (chamar antes de qualquer POST)")
    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    @Operation(summary = "Cadastro. Resposta idêntica para e-mails novos e já cadastrados.")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public MessageResponse register(@Valid @RequestBody AuthRequests.Register req, HttpServletRequest http) {
        auth.register(req, ClientInfo.ip(http));
        return new MessageResponse(AuthService.REGISTER_MESSAGE);
    }

    @Operation(summary = "Confirma o e-mail com o token recebido")
    @PostMapping("/verify-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyEmail(@Valid @RequestBody AuthRequests.Token req) {
        auth.verifyEmail(req.token());
    }

    @Operation(summary = "Reenvia o e-mail de confirmação")
    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public MessageResponse resendVerification(@Valid @RequestBody AuthRequests.EmailOnly req, HttpServletRequest http) {
        auth.resendVerification(req.email(), ClientInfo.ip(http));
        return new MessageResponse(AuthService.REGISTER_MESSAGE);
    }

    @Operation(summary = "Login. Define os cookies HttpOnly de sessão.")
    @PostMapping("/login")
    public MeResponse login(@Valid @RequestBody AuthRequests.Login req, HttpServletRequest http, HttpServletResponse response) {
        AuthService.LoginResult result = auth.login(req, ClientInfo.ip(http), ClientInfo.userAgent(http));
        IssuedSession s = result.session();
        cookies.writeSession(response, s.accessToken(), s.refreshToken(), s.refreshMaxAge());
        return userService.me(result.userId());
    }

    @Operation(summary = "Renova a sessão (rotação do refresh token)")
    @PostMapping("/refresh")
    public ResponseEntity<Void> refresh(HttpServletRequest http, HttpServletResponse response) {
        String ip = ClientInfo.ip(http);
        rateLimiter.check("refresh:ip:" + ip, props.rateLimit().refreshPerIp());
        String raw = cookies.read(http, AuthCookies.REFRESH).orElse(null);
        if (raw == null) {
            cookies.clear(response);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_INVALID", "Sua sessão expirou. Faça login novamente.");
        }
        try {
            IssuedSession s = sessions.rotate(raw, ClientInfo.userAgent(http), ip);
            cookies.writeSession(response, s.accessToken(), s.refreshToken(), s.refreshMaxAge());
            return ResponseEntity.noContent().build();
        } catch (ApiException e) {
            cookies.clear(response);
            throw e;
        }
    }

    @Operation(summary = "Encerra a sessão atual")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest http, HttpServletResponse response) {
        cookies.read(http, AuthCookies.REFRESH).ifPresent(raw -> sessions.endByRefreshToken(raw, ClientInfo.ip(http)));
        cookies.clear(response);
    }

    @Operation(summary = "Encerra todas as sessões do usuário (todos os dispositivos)")
    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll(@AuthenticationPrincipal AuthUser user, HttpServletRequest http, HttpServletResponse response) {
        sessions.endAll(user.id());
        events.record(SecurityEventType.LOGOUT_ALL, user.id(), ClientInfo.ip(http));
        cookies.clear(response);
    }

    @Operation(summary = "Solicita redefinição de senha. Resposta idêntica exista ou não a conta.")
    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public MessageResponse forgotPassword(@Valid @RequestBody AuthRequests.EmailOnly req, HttpServletRequest http) {
        auth.forgotPassword(req.email(), ClientInfo.ip(http));
        return new MessageResponse(AuthService.FORGOT_MESSAGE);
    }

    @Operation(summary = "Redefine a senha com o token recebido por e-mail")
    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody AuthRequests.ResetPassword req, HttpServletRequest http,
                              HttpServletResponse response) {
        auth.resetPassword(req, ClientInfo.ip(http));
        cookies.clear(response);
    }
}
