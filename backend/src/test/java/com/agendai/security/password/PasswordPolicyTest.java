package com.agendai.security.password;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agendai.common.error.ApiException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTest {

    private final PasswordPolicy policy = new PasswordPolicy();

    @ParameterizedTest
    @ValueSource(strings = {"Correta-Cavalo-Bateria-42", "uma frase longa e fácil de lembrar", "x9!Kp2#vLq8z"})
    void acceptsStrongPasswords(String password) {
        assertThatCode(() -> policy.validate(password, "joana@exemplo.com", "Joana Prado")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "curta1!",              // < 10
        "Password123",          // comum (case-insensitive)
        "qwertyuiop",           // comum
        "aaaaaaaaaaaaa",        // repetitiva
        "ababababababab",       // repetitiva
        "joana-2026-secreta",   // contém o e-mail
        "prado-minha-senha",    // contém o nome
    })
    void rejectsWeakPasswords(String password) {
        assertThatThrownBy(() -> policy.validate(password, "joana@exemplo.com", "Joana Prado"))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("code", "WEAK_PASSWORD");
    }

    @org.junit.jupiter.api.Test
    void rejectsOverlyLongPasswords() {
        assertThatThrownBy(() -> policy.validate("a1b2c3d4e5".repeat(13), "x@y.com", "X"))
                .isInstanceOf(ApiException.class);
    }
}
