package com.agendai.auth.dto;

import com.agendai.security.SecureTokens;
import com.agendai.security.password.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * DTOs de entrada da autenticação. Cada operação aceita SOMENTE os campos
 * listados aqui; campos extras (ex.: "status", "role") fazem a requisição ser
 * rejeitada (proteção contra mass assignment).
 */
public final class AuthRequests {

    private AuthRequests() {}

    public static final String NAME_PATTERN = "^[^\\p{Cntrl}<>]+$";
    public static final String PHONE_PATTERN = "^\\+?[0-9]{8,15}$";

    public record Register(
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH)
            @Schema(format = "password") String password,
            @NotBlank @Size(min = 2, max = 120) @Pattern(regexp = NAME_PATTERN) String fullName,
            @Pattern(regexp = PHONE_PATTERN, message = "telefone deve conter de 8 a 15 dígitos") String phone,
            @NotNull @AssertTrue(message = "é preciso aceitar os Termos de Uso e a Política de Privacidade")
            Boolean acceptTerms) {}

    public record Login(
            @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(max = PasswordPolicy.MAX_LENGTH) @Schema(format = "password") String password) {}

    public record EmailOnly(@NotBlank @Email @Size(max = 254) String email) {}

    public record Token(@NotBlank @Pattern(regexp = SecureTokens.FORMAT) String token) {}

    public record ResetPassword(
            @NotBlank @Pattern(regexp = SecureTokens.FORMAT) String token,
            @NotNull @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH)
            @Schema(format = "password") String newPassword) {}
}
