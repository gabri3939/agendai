package com.agendai.common.error;

import org.springframework.http.HttpStatus;

/**
 * Exceção de domínio com código estável (para o frontend) e mensagem segura
 * para o usuário final. Nunca carregue detalhes internos na mensagem.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String userMessage) {
        super(userMessage);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
