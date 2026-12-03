package com.agendai.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Tokens opacos (refresh, recuperação de senha, verificação de e-mail):
 * 256 bits de aleatoriedade criptográfica. No banco fica apenas o SHA-256,
 * de modo que um vazamento do banco não permite usar os tokens.
 */
public final class SecureTokens {

    private static final SecureRandom RANDOM = new SecureRandom();
    public static final String FORMAT = "^[A-Za-z0-9_-]{43}$";

    private SecureTokens() {}

    public static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }
}
