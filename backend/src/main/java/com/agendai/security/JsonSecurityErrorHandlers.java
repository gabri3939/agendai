package com.agendai.security;

import com.agendai.common.error.Problems;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

/** Respostas 401/403 da camada de segurança no mesmo formato (Problem Details) do restante da API. */
@Component
public class JsonSecurityErrorHandlers {

    private final ObjectMapper mapper;

    public JsonSecurityErrorHandlers(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public AuthenticationEntryPoint entryPoint() {
        return (request, response, ex) -> write(response,
                Problems.of(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Faça login para continuar."));
    }

    public AccessDeniedHandler accessDeniedHandler() {
        return (request, response, ex) -> write(response, ex instanceof CsrfException
                ? Problems.of(HttpStatus.FORBIDDEN, "CSRF_INVALID", "Sessão de segurança inválida. Recarregue a página.")
                : Problems.of(HttpStatus.FORBIDDEN, "FORBIDDEN", "Você não tem permissão para esta operação."));
    }

    private void write(HttpServletResponse response, ProblemDetail problem) throws IOException {
        response.setStatus(problem.getStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), problem);
    }
}
