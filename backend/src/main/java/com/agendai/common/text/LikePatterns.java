package com.agendai.common.text;

import java.util.Locale;

/** Monta padrões LIKE seguros: escapa \, % e _ para que o usuário não injete curingas. */
public final class LikePatterns {

    private LikePatterns() {}

    public static String contains(String term) {
        if (term == null || term.isBlank()) {
            return null;
        }
        String escaped = term.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
