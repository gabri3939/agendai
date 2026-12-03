package com.agendai.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Parâmetros de autenticação e sessão (prefixo {@code app.security}). */
@Validated
@ConfigurationProperties(prefix = "app.security")
public record AuthProperties(
        @Valid @NotNull Jwt jwt,
        @Valid @NotNull Session session,
        boolean cookieSecure,
        @Valid @NotNull Tokens tokens,
        @Valid @NotNull Lockout lockout,
        @Valid @NotNull RateLimit rateLimit) {

    public record Jwt(@NotBlank String secret, @NotBlank String issuer, @NotBlank String audience,
                      @NotNull Duration accessTtl) {}

    /** refreshTtl: validade de cada refresh token; absoluteTtl: vida máxima da sessão. */
    public record Session(@NotNull Duration refreshTtl, @NotNull Duration absoluteTtl) {}

    public record Tokens(@NotNull Duration passwordResetTtl, @NotNull Duration emailVerificationTtl) {}

    /** Falhas consecutivas até o primeiro bloqueio temporário. */
    public record Lockout(@Min(3) int threshold) {}

    /** Limites por minuto. */
    public record RateLimit(@Min(1) int loginPerIp, @Min(1) int loginPerEmail, @Min(1) int registerPerIp,
                            @Min(1) int passwordResetPerIp, @Min(1) int passwordResetPerEmail,
                            @Min(1) int refreshPerIp, @Min(1) int publicPerIp,
                            @Min(1) int bookingPerUser) {}
}
