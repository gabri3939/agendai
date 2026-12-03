package com.agendai.privacy;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param contactEmail       caixa que recebe as mensagens do canal de contato
 * @param contactPerIpMinute limite de envios do formulário por IP e por minuto
 */
@Validated
@ConfigurationProperties(prefix = "app.privacy")
public record PrivacyProperties(@NotBlank @Email String contactEmail, @Min(1) int contactPerIpMinute) {}
