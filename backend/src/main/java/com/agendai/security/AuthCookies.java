package com.agendai.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Cookies de sessão. Os tokens NUNCA ficam acessíveis ao JavaScript
 * (HttpOnly), não trafegam em HTTP puro em produção (Secure) e não são
 * enviados em requisições de outros sites (SameSite=Strict).
 * O refresh token só é enviado aos endpoints de autenticação (Path).
 */
@Component
public class AuthCookies {

    public static final String ACCESS = "agendai_at";
    public static final String REFRESH = "agendai_rt";
    static final String ACCESS_PATH = "/api";
    static final String REFRESH_PATH = "/api/v1/auth";

    private final AuthProperties props;

    public AuthCookies(AuthProperties props) {
        this.props = props;
    }

    public void writeSession(HttpServletResponse response, String accessToken, String refreshToken, Duration refreshMaxAge) {
        add(response, cookie(ACCESS, accessToken, ACCESS_PATH, props.jwt().accessTtl()));
        add(response, cookie(REFRESH, refreshToken, REFRESH_PATH, refreshMaxAge));
    }

    public void clear(HttpServletResponse response) {
        add(response, cookie(ACCESS, "", ACCESS_PATH, Duration.ZERO));
        add(response, cookie(REFRESH, "", REFRESH_PATH, Duration.ZERO));
    }

    public Optional<String> read(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        return Arrays.stream(cookies)
                .filter(c -> name.equals(c.getName()))
                .map(Cookie::getValue)
                .filter(v -> v != null && !v.isBlank() && v.length() <= 4096)
                .findFirst();
    }

    private ResponseCookie cookie(String name, String value, String path, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(props.cookieSecure())
                .sameSite("Strict")
                .path(path)
                .maxAge(maxAge)
                .build();
    }

    private static void add(HttpServletResponse response, ResponseCookie cookie) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
