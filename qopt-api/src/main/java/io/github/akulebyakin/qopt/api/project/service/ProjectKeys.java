package io.github.akulebyakin.qopt.api.project.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Project access keys (US7.1, ADR 0007), ported from {@code qopt-platform}'s {@code ProjectTokens}: 32 random bytes
 * from {@link SecureRandom}, base64url without padding (43 characters, the shape {@code qopt-ingest} accepts). Only the
 * SHA-256 digest and the last four characters are stored; the plain key is shown once.
 */
final class ProjectKeys {

    static final int KEY_BYTES = 32;

    /** Length of an encoded key: 32 bytes in base64url without padding. */
    static final int KEY_LENGTH = 43;

    /** Characters of the key kept as hint (SCR-04). */
    static final int HINT_LENGTH = 4;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private ProjectKeys() {
    }

    /** A new random key. */
    static String generate() {
        byte[] bytes = new byte[KEY_BYTES];
        RANDOM.nextBytes(bytes);
        return ENCODER.encodeToString(bytes);
    }

    /** SHA-256 digest of the key's UTF-8 bytes, as {@code qopt-ingest} computes it. */
    static byte[] sha256(String key) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", e);
        }
    }

    /** The last four characters, shown masked on SCR-04. */
    static String hint(String key) {
        return key.substring(key.length() - HINT_LENGTH);
    }
}
