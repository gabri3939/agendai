package com.agendai.ai;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuração do assistente (prefixo {@code app.ai}). A chave da API vem de
 * variável de ambiente e NUNCA é exposta ao frontend nem registrada em log.
 */
@Validated
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(
        @NotBlank String provider,
        String apiKey,
        @NotBlank String model,
        @NotBlank String effort,
        boolean refusalFallback,
        Duration timeout,
        @Min(1) @Max(10) int maxToolIterations,
        @Min(1) long maxOutputTokens,
        @Min(1) long monthlyTokenBudgetPerBusiness,
        @Min(1) int rateLimitPerMinute,
        @Min(1) @Max(4000) int maxUserMessageChars,
        @Min(4) int maxMessagesPerConversation,
        Duration pendingActionTtl) {

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }
}
