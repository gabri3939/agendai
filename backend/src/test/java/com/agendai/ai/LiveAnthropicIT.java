package com.agendai.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendai.support.SchedulingTestBase;
import com.agendai.support.WebClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Teste contra a API REAL da Anthropic (consome tokens pagos).
 * Só executa com ANTHROPIC_API_KEY definida E -Dai.live=true:
 *
 *   ./mvnw test -Dtest=LiveAnthropicIT -Dai.live=true
 */
@EnabledIfSystemProperty(named = "ai.live", matches = "true")
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class LiveAnthropicIT extends SchedulingTestBase {

    @DynamicPropertySource
    static void realProvider(DynamicPropertyRegistry registry) {
        registry.add("app.ai.provider", () -> "anthropic");
        registry.add("app.ai.api-key", () -> System.getenv("ANTHROPIC_API_KEY"));
    }

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void realModelUsesToolsAndNeverBooksWithoutConfirmation() {
        Scenario s = bookableBusiness();
        WebClient customer = registeredAndLoggedIn(uniqueEmail());
        String conv = assertStatus(customer.post("/api/v1/assistant/conversations",
                Map.of("businessId", s.businessId(), "kind", "CUSTOMER")), 201).json().path("id").asText();

        JsonNode reply = assertStatus(customer.post("/api/v1/assistant/conversations/" + conv + "/messages",
                Map.of("text", "Quero marcar um Corte 60 no dia " + s.date() + " às 10h, com qualquer profissional.")), 200).json();

        System.out.println("Resposta do modelo: " + reply.path("message").path("text").asText());
        assertThat(reply.path("pendingActions")).as("o modelo deve propor a reserva via ferramenta").isNotEmpty();
        assertThat(reply.path("pendingActions").get(0).path("summary").path("startsAt").asText()).contains("T10:00");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointments WHERE business_id = ?::uuid", Integer.class, s.businessId()))
                .as("nada é agendado sem confirmação").isZero();
    }
}
