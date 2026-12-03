package com.agendai.ai;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Guarda de saída contra vazamento das instruções internas (OWASP LLM07).
 *
 * O modelo recebe a ordem de não revelar o prompt, mas pode obedecer a um
 * ataque. Por isso o servidor compara cada resposta com as instruções em
 * sequências de {@value #N} palavras normalizadas (sem acento, pontuação ou
 * maiúsculas). Uma resposta legítima pode até repetir uma expressão curta das
 * regras, mas não {@value #THRESHOLD} trechos inteiros; um vazamento repete
 * dezenas ou centenas.
 */
final class PromptLeakGuard {

    static final int N = 8;
    static final int THRESHOLD = 2;

    private final Set<String> shingles = new HashSet<>();

    PromptLeakGuard(String... prompts) {
        for (String prompt : prompts) {
            List<String> w = words(prompt);
            for (int i = 0; i + N <= w.size(); i++) {
                shingles.add(String.join(" ", w.subList(i, i + N)));
            }
        }
    }

    /** true se a resposta reproduz trechos das instruções internas. */
    boolean leaks(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        List<String> w = words(text);
        int hits = 0;
        for (int i = 0; i + N <= w.size(); i++) {
            if (shingles.contains(String.join(" ", w.subList(i, i + N))) && ++hits >= THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    static List<String> words(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .strip();
        List<String> out = new ArrayList<>();
        for (String w : plain.split(" ")) {
            if (!w.isEmpty()) {
                out.add(w);
            }
        }
        return out;
    }
}
