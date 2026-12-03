package com.agendai.privacy;

import com.agendai.auth.dto.AuthRequests;
import com.agendai.security.password.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class PrivacyDtos {

    private PrivacyDtos() {}

    /** Exclusão da conta: operação sensível, exige a senha atual e uma confirmação digitada. */
    public record DeleteAccount(
            @NotBlank @Size(max = PasswordPolicy.MAX_LENGTH) @Schema(format = "password") String currentPassword,
            @NotNull @Pattern(regexp = "EXCLUIR", message = "digite EXCLUIR para confirmar") String confirmation) {}

    public enum Subject { DUVIDA, SUPORTE, PRIVACIDADE, DIREITOS_TITULAR, OUTRO }

    public record ContactRequest(
            @NotBlank @Size(min = 2, max = 120) @Pattern(regexp = AuthRequests.NAME_PATTERN) String name,
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull Subject subject,
            @NotBlank @Size(min = 10, max = 2000) @Pattern(regexp = MESSAGE_PATTERN,
                    message = "a mensagem contém caracteres inválidos") String message) {}

    /** Texto livre de várias linhas: permite quebra de linha e tabulação, nenhum outro caractere de controle. */
    public static final String MESSAGE_PATTERN = "^(?:[^\\p{Cntrl}]|[\\n\\r\\t])*$";

    public record ContactAccepted(String protocol) {}
}
