package io.github.akulebyakin.qopt.ingest.key;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * The lookup part of the project access keys (US7.1, ADR 0007): a key is 32 random bytes in base64url without
 * padding, and only its SHA-256 digest is stored. Keys are created by the API service; this service only checks them.
 */
public final class ProjectKeys {

    /** Length of an encoded key: 32 bytes in base64url without padding. */
    public static final int KEY_LENGTH = 43;

    private ProjectKeys() {
    }

    /** SHA-256 digest of the key's UTF-8 bytes, as stored in {@code project.token_sha256}. */
    public static byte[] sha256(String key) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", e);
        }
    }

    /** Lower-case hex of the digest: the cache key of {@code projectByKeyDigest}. */
    public static String digestHex(String key) {
        return HexFormat.of().formatHex(sha256(key));
    }

    /** Cheap shape check before hashing: 43 characters of the base64url alphabet. */
    public static boolean isWellFormed(String key) {
        if (key == null || key.length() != KEY_LENGTH) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
