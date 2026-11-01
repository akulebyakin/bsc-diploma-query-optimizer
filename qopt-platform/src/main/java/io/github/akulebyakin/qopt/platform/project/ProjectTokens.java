package io.github.akulebyakin.qopt.platform.project;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Project ingest tokens (US7.1, ADR 0007): 32 random bytes from {@link SecureRandom}, base64url without padding.
 * Only the SHA-256 digest of a token is stored; the plain token is shown once at registration.
 */
public final class ProjectTokens {

    static final int TOKEN_BYTES = 32;

    /** Length of an encoded token: 32 bytes in base64url without padding. */
    public static final int TOKEN_LENGTH = 43;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private ProjectTokens() {
    }

    public static String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return ENCODER.encodeToString(bytes);
    }

    public static byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", e);
        }
    }

    /** Compares a presented token with a stored digest in constant time. */
    public static boolean matches(String token, byte[] storedSha256) {
        return MessageDigest.isEqual(sha256(token), storedSha256);
    }

    /** Cheap shape check before hashing: 43 characters of the base64url alphabet. */
    public static boolean isWellFormed(String token) {
        if (token == null || token.length() != TOKEN_LENGTH) {
            return false;
        }
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
