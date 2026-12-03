package com.agendai.ai.tools;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;

/**
 * Leitura VALIDADA dos argumentos que o modelo envia para uma ferramenta.
 * O modelo é tratado como cliente não confiável: tipos, formatos, tamanhos e
 * campos permitidos são conferidos aqui, antes de qualquer acesso a dados.
 */
public final class ToolArgs {

    private final JsonNode input;

    public ToolArgs(JsonNode input, Set<String> allowedFields) {
        this.input = input == null || input.isNull() ? com.fasterxml.jackson.databind.node.NullNode.getInstance() : input;
        if (!this.input.isObject() && !this.input.isNull()) {
            throw new ToolInputException("Os argumentos devem ser um objeto JSON.");
        }
        for (Iterator<String> it = this.input.fieldNames(); it.hasNext(); ) {
            String field = it.next();
            if (!allowedFields.contains(field)) {
                throw new ToolInputException("Campo não permitido: " + field);
            }
        }
    }

    public UUID requiredUuid(String field) {
        UUID v = optionalUuid(field);
        if (v == null) {
            throw new ToolInputException("Informe " + field + "." + idHint(field));
        }
        return v;
    }

    public UUID optionalUuid(String field) {
        String raw = optionalString(field, 64);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.strip());
        } catch (IllegalArgumentException e) {
            throw new ToolInputException(field + " deve ser um id (UUID) retornado por outra ferramenta; nunca invente ids."
                    + idHint(field));
        }
    }

    /** Diz ao modelo de onde vem cada id (ajuda modelos menores a seguir a ordem certa). */
    private static String idHint(String field) {
        return switch (field) {
            case "servico_id", "profissional_id" -> " Chame consultar_servicos para obter os ids.";
            case "agendamento_id" -> " Chame consultar_agendamentos_do_usuario para obter os ids.";
            default -> "";
        };
    }

    public LocalDate requiredDate(String field) {
        String raw = optionalString(field, 10);
        if (raw == null) {
            throw new ToolInputException("Informe " + field + " (AAAA-MM-DD).");
        }
        try {
            return LocalDate.parse(raw.strip());
        } catch (DateTimeParseException e) {
            throw new ToolInputException(field + " deve estar no formato AAAA-MM-DD.");
        }
    }

    public LocalTime optionalTime(String field) {
        String raw = optionalString(field, 5);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(raw.strip());
        } catch (DateTimeParseException e) {
            throw new ToolInputException(field + " deve estar no formato HH:MM.");
        }
    }

    public OffsetDateTime requiredDateTime(String field) {
        String raw = optionalString(field, 40);
        if (raw == null) {
            throw new ToolInputException("Informe " + field + ".");
        }
        try {
            return OffsetDateTime.parse(raw.strip());
        } catch (DateTimeParseException e) {
            throw new ToolInputException(field + " deve ser data e hora ISO-8601 com fuso, como retornado por consultar_disponibilidade.");
        }
    }

    public String optionalString(String field, int maxLength) {
        JsonNode node = input.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            throw new ToolInputException(field + " deve ser texto.");
        }
        String value = node.asText();
        if (value.length() > maxLength) {
            throw new ToolInputException(field + " excede " + maxLength + " caracteres.");
        }
        return value.replaceAll("\\p{Cntrl}", " ");
    }

    public int optionalInt(String field, int defaultValue, int min, int max) {
        JsonNode node = input.get(field);
        if (node == null || node.isNull()) {
            return defaultValue;
        }
        if (!node.canConvertToInt()) {
            throw new ToolInputException(field + " deve ser um número inteiro.");
        }
        return Math.max(min, Math.min(max, node.asInt()));
    }

    /** Erro de entrada: devolvido ao modelo como tool_result com is_error, para que ele corrija. */
    public static class ToolInputException extends RuntimeException {
        public ToolInputException(String message) {
            super(message);
        }
    }
}
