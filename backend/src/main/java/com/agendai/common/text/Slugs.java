package com.agendai.common.text;

import java.text.Normalizer;
import java.util.Locale;

public final class Slugs {

    public static final String PATTERN = "^[a-z0-9]+(-[a-z0-9]+)*$";

    private Slugs() {}

    /** "Barbearia São João!" → "barbearia-sao-joao" */
    public static String from(String text) {
        String ascii = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        String slug = ascii.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (slug.length() > 50) {
            slug = slug.substring(0, 50).replaceAll("-+$", "");
        }
        return slug.length() < 3 ? "negocio" + (slug.isEmpty() ? "" : "-" + slug) : slug;
    }
}
