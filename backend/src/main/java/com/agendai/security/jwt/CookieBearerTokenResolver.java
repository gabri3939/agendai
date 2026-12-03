package com.agendai.security.jwt;

import com.agendai.security.AuthCookies;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.stereotype.Component;

/**
 * Lê o access token SOMENTE do cookie HttpOnly (o header Authorization é
 * ignorado: não há tokens acessíveis ao JavaScript).
 *
 * Nos endpoints públicos de autenticação o cookie é ignorado, para que um
 * access token expirado não impeça o login ou a renovação da sessão.
 */
@Component
public class CookieBearerTokenResolver implements BearerTokenResolver {

    private static final String AUTH_PREFIX = "/api/v1/auth/";
    private static final String PUBLIC_PREFIX = "/api/v1/public/";
    private static final Set<String> AUTHENTICATED_AUTH_PATHS = Set.of("/api/v1/auth/logout-all");

    private final AuthCookies cookies;

    public CookieBearerTokenResolver(AuthCookies cookies) {
        this.cookies = cookies;
    }

    @Override
    public String resolve(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.startsWith(AUTH_PREFIX) && !AUTHENTICATED_AUTH_PATHS.contains(path)) {
            return null;
        }
        if (path.startsWith(PUBLIC_PREFIX)) {
            return null; // vitrine pública: não depende de sessão
        }
        return cookies.read(request, AuthCookies.ACCESS).orElse(null);
    }
}
