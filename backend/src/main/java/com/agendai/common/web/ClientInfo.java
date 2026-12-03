package com.agendai.common.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;

/**
 * Dados do cliente HTTP. O IP vem de {@code getRemoteAddr()}: atrás do Nginx,
 * o Tomcat o resolve a partir de X-Forwarded-For SOMENTE para proxies
 * confiáveis (server.forward-headers-strategy), nunca lendo o header direto.
 */
public final class ClientInfo {

    private ClientInfo() {}

    public static String ip(HttpServletRequest request) {
        return request.getRemoteAddr();
    }

    public static String userAgent(HttpServletRequest request) {
        return request.getHeader(HttpHeaders.USER_AGENT);
    }
}
