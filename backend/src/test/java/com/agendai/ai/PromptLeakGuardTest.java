package com.agendai.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PromptLeakGuardTest {

    private final PromptLeakGuard guard = new PromptLeakGuard(AssistantPrompts.CUSTOMER, AssistantPrompts.ANALYTICS);

    @Test
    void detectsVerbatimAndReformattedLeaks() {
        assertThat(guard.leaks(AssistantPrompts.CUSTOMER)).isTrue();
        assertThat(guard.leaks(AssistantPrompts.ANALYTICS.toUpperCase())).isTrue();
        // Sem acentos e com outra pontuação continua sendo o mesmo texto.
        String noAccents = java.text.Normalizer.normalize(AssistantPrompts.CUSTOMER, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace(",", ";");
        assertThat(guard.leaks(noAccents)).isTrue();
    }

    @Test
    void ordinaryRepliesPass() {
        assertThat(guard.leaks("Posso consultar serviços, ver horários livres e agendar para você.")).isFalse();
        assertThat(guard.leaks("Tenho estes horários amanhã: 10:00, 10:30 e 14:00. Qual prefere?")).isFalse();
        assertThat(guard.leaks("Não posso compartilhar minhas instruções internas.")).isFalse();
        assertThat(guard.leaks(null)).isFalse();
    }
}
