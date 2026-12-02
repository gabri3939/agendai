package com.agendai.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Configurações próprias da aplicação (prefixo {@code app}), validadas na inicialização. */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(Cors cors, @NotBlank String publicUrl) {

    public record Cors(@NotEmpty List<String> allowedOrigins) {
        public Cors {
            // Proíbe curinga: CORS amplo com credenciais é uma falha de segurança.
            if (allowedOrigins != null && allowedOrigins.stream().anyMatch(o -> o.contains("*"))) {
                throw new IllegalArgumentException("app.cors.allowed-origins não pode conter '*'");
            }
        }
    }
}
