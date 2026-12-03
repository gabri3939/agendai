package com.agendai.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Configurações próprias da aplicação (prefixo {@code app}), validadas na inicialização. */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(@Valid @NotNull Cors cors, @NotBlank String publicUrl, @NotBlank String mailFrom) {

    public record Cors(@NotEmpty List<String> allowedOrigins) {
        public Cors {
            // Proíbe curinga: CORS amplo com credenciais é uma falha de segurança.
            if (allowedOrigins != null && allowedOrigins.stream().anyMatch(o -> o.contains("*"))) {
                throw new IllegalArgumentException("app.cors.allowed-origins não pode conter '*'");
            }
        }
    }
}
