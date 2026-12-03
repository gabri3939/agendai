package com.agendai.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextUtilsTest {

    @Test
    void slugRemovesAccentsAndSymbols() {
        assertThat(Slugs.from("Barbearia São João!")).isEqualTo("barbearia-sao-joao");
        assertThat(Slugs.from("  Clínica  &  Estética -- Ágata ")).isEqualTo("clinica-estetica-agata");
        assertThat(Slugs.from("!!")).isEqualTo("negocio");
        assertThat(Slugs.from("a".repeat(80))).hasSize(50).matches(Slugs.PATTERN);
    }

    @Test
    void likePatternEscapesWildcards() {
        assertThat(LikePatterns.contains("50%_off\\")).isEqualTo("%50\\%\\_off\\\\%");
        assertThat(LikePatterns.contains("  ")).isNull();
        assertThat(LikePatterns.contains(null)).isNull();
    }
}
