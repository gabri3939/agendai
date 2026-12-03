package com.agendai.user;

import java.util.Locale;

/** Normalização única de e-mails (trim + minúsculas), aplicada antes de qualquer busca ou gravação. */
public final class EmailNormalizer {

    private EmailNormalizer() {}

    public static String normalize(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }
}
