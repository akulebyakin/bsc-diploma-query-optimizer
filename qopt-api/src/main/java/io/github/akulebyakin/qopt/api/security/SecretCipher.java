package io.github.akulebyakin.qopt.api.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypts secrets that people enter in the web interface, such as the provider keys of {@code assistant_model_setting}
 * (ADR 0054) and the GitHub token of {@code repository_connection} (ADR 0092): AES-256-GCM with a random 96-bit nonce
 * per value, stored as nonce followed by ciphertext and tag. Every purpose has its own key, so a value of one table
 * cannot be read as one of the other. The AES key is derived with HKDF-SHA256 (RFC 5869) from
 * a secret in the environment of qopt-api ({@code QOPT_ASSISTANT_SETTINGS_SECRET}, else the API's Keycloak client
 * secret), so a copy of the database alone does not reveal a key. Without a secret of at least
 * {@link #MIN_SECRET_LENGTH} characters no key can be stored. A changed secret makes the stored keys unreadable: the
 * person enters them again.
 */
public final class SecretCipher {

    public static final int MIN_SECRET_LENGTH = 16;

    /** Purpose of the assistant's provider keys. */
    public static final String ASSISTANT_KEYS = "qopt assistant model settings v1";
    /** Purpose of the GitHub tokens. */
    public static final String REPOSITORY_TOKENS = "qopt repository tokens v1";
    /** Purpose of the private key and the client secret of the GitHub App (ADR 0102). */
    public static final String GITHUB_APP = "qopt github app v1";

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public SecretCipher(String secret, String purpose) {
        this.key = secret == null || secret.strip().length() < MIN_SECRET_LENGTH ? null
                : new SecretKeySpec(hkdf(secret.strip().getBytes(StandardCharsets.UTF_8), purpose), "AES");
    }

    /** True when keys can be stored and read. */
    public boolean available() {
        return key != null;
    }

    /** @throws IllegalStateException when no secret is configured */
    public byte[] encrypt(String plain) {
        requireKey();
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] sealed = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(nonce.length + sealed.length).put(nonce).put(sealed).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM is not available", e);
        }
    }

    /**
     * @throws IllegalStateException when no secret is configured, or the value was sealed with another secret or was
     *                               changed
     */
    public String decrypt(byte[] value) {
        requireKey();
        if (value == null || value.length <= NONCE_BYTES) {
            throw new IllegalStateException("not an encrypted value");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key,
                    new GCMParameterSpec(TAG_BITS, Arrays.copyOfRange(value, 0, NONCE_BYTES)));
            return new String(cipher.doFinal(value, NONCE_BYTES, value.length - NONCE_BYTES),
                    StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("the value cannot be decrypted with the configured secret", e);
        }
    }

    private void requireKey() {
        if (key == null) {
            throw new IllegalStateException("no secret to encrypt keys (QOPT_ASSISTANT_SETTINGS_SECRET)");
        }
    }

    /** HKDF-SHA256 with an all-zero salt and the purpose as info, 32 bytes of output (one block). */
    static byte[] hkdf(byte[] secret, String info) {
        try {
            Mac extract = Mac.getInstance("HmacSHA256");
            extract.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
            byte[] prk = extract.doFinal(secret);
            Mac expand = Mac.getInstance("HmacSHA256");
            expand.init(new SecretKeySpec(prk, "HmacSHA256"));
            expand.update(info.getBytes(StandardCharsets.US_ASCII));
            expand.update((byte) 1);
            return expand.doFinal();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available", e);
        }
    }
}
