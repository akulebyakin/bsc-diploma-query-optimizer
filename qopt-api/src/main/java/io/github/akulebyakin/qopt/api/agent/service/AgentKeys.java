package io.github.akulebyakin.qopt.api.agent.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Agent keys (ADR 0063): the prefix {@value #PREFIX} and 32 random bytes in base64url without padding, 47 characters.
 * The prefix tells them apart from Keycloak tokens and lets secret scanners find them. Only the SHA-256 digest and the
 * last four characters are stored; the plain key is shown once.
 */
public final class AgentKeys {

    public static final String PREFIX = "qak_";

    static final int KEY_BYTES = 32;
    static final int KEY_LENGTH = PREFIX.length() + 43;
    static final int HINT_LENGTH = 4;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private AgentKeys() {
    }

    static String generate() {
        byte[] bytes = new byte[KEY_BYTES];
        RANDOM.nextBytes(bytes);
        return PREFIX + ENCODER.encodeToString(bytes);
    }

    /** True for a string that has the form of an agent key (checked before any database read). */
    public static boolean looksLikeKey(String value) {
        return value != null && value.length() == KEY_LENGTH && value.startsWith(PREFIX)
                && value.substring(PREFIX.length()).chars().allMatch(AgentKeys::base64Url);
    }

    static byte[] sha256(String key) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", e);
        }
    }

    static String hint(String key) {
        return key.substring(key.length() - HINT_LENGTH);
    }

    private static boolean base64Url(int c) {
        return c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '-' || c == '_';
    }
}
