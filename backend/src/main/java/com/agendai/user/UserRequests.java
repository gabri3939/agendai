package com.agendai.user;

import com.agendai.auth.dto.AuthRequests;
import com.agendai.security.password.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class UserRequests {

    private UserRequests() {}

    /** Somente nome e telefone são editáveis aqui. E-mail, status e papéis não. */
    public record UpdateProfile(
            @NotBlank @Size(min = 2, max = 120) @Pattern(regexp = AuthRequests.NAME_PATTERN) String fullName,
            @Pattern(regexp = AuthRequests.PHONE_PATTERN, message = "telefone deve conter de 8 a 15 dígitos") String phone) {}

    /** Operação sensível: exige a senha atual (reautenticação). */
    public record ChangePassword(
            @NotBlank @Size(max = PasswordPolicy.MAX_LENGTH) @Schema(format = "password") String currentPassword,
            @NotNull @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH)
            @Schema(format = "password") String newPassword) {}
}
