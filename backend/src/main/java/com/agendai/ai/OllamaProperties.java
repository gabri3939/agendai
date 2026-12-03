package com.agendai.ai;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Provedor local e gratuito (Ollama), prefixo {@code app.ai.ollama}. Usado
 * quando {@code app.ai.provider=ollama}: o modelo roda na própria máquina e
 * nenhum dado sai dela.
 *
 * @param url         endereço do servidor Ollama (só http/https)
 * @param model       modelo com suporte a ferramentas (ex.: qwen3:8b)
 * @param contextSize janela de contexto pedida ao Ollama (o padrão dele é pequeno
 *                    demais para o prompt + definições das ferramentas)
 * @param think       liga/desliga o raciocínio em modelos que o suportam (ex.: qwen3);
 *                    vazio = não envia (padrão do modelo)
 */
@Validated
@ConfigurationProperties(prefix = "app.ai.ollama")
public record OllamaProperties(
        @NotBlank @Pattern(regexp = "^https?://[^\\s]+$") String url,
        @NotBlank String model,
        @Min(2048) @Max(131072) int contextSize,
        @Min(256) @Max(16000) int maxOutputTokens,
        Boolean think) {}
