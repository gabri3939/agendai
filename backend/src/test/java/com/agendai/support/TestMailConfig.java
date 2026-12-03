package com.agendai.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class TestMailConfig {

    @Bean
    @Primary
    public CapturingMailGateway capturingMailGateway() {
        return new CapturingMailGateway();
    }

    /** Provedor de IA roteirizado (selecionado por app.ai.provider=fake no perfil de teste). */
    @Bean
    public FakeLlmProvider fakeLlmProvider() {
        return new FakeLlmProvider();
    }
}
