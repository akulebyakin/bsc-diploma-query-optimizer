package io.github.akulebyakin.qopt.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class SecretCipherTest {

    final SecretCipher cipher = new SecretCipher("a-client-secret-of-32-characters", SecretCipher.ASSISTANT_KEYS);

    @Test
    void encryptsWithAFreshNonceAndDecryptsBack() {
        byte[] first = cipher.encrypt("sk-test-1234");
        byte[] second = cipher.encrypt("sk-test-1234");
        assertThat(first).isNotEqualTo(second);
        assertThat(new String(first, StandardCharsets.ISO_8859_1)).doesNotContain("sk-test");
        assertThat(cipher.decrypt(first)).isEqualTo("sk-test-1234");
        assertThat(cipher.decrypt(second)).isEqualTo("sk-test-1234");
    }

    @Test
    void anotherSecretOrAChangedValueCannotBeRead() {
        byte[] sealed = cipher.encrypt("sk-test-1234");
        assertThatThrownBy(() -> new SecretCipher("another-secret-of-enough-length", SecretCipher.ASSISTANT_KEYS).decrypt(sealed))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher("a-client-secret-of-32-characters", SecretCipher.REPOSITORY_TOKENS)
                .decrypt(sealed)).as("another purpose").isInstanceOf(IllegalStateException.class);
        sealed[sealed.length - 1] ^= 1;
        assertThatThrownBy(() -> cipher.decrypt(sealed)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aMissingOrShortSecretStoresNothing() {
        assertThat(new SecretCipher(null, SecretCipher.ASSISTANT_KEYS).available()).isFalse();
        assertThat(new SecretCipher("too-short", SecretCipher.ASSISTANT_KEYS).available()).isFalse();
        assertThat(cipher.available()).isTrue();
        assertThatThrownBy(() -> new SecretCipher("", SecretCipher.ASSISTANT_KEYS).encrypt("x")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void derivesTheKeyWithHkdfSha256() {
        // RFC 5869 is HMAC based; the same secret always gives the same 32-byte key
        assertThat(SecretCipher.hkdf("secret".getBytes(StandardCharsets.UTF_8), SecretCipher.ASSISTANT_KEYS)).hasSize(32)
                .isEqualTo(SecretCipher.hkdf("secret".getBytes(StandardCharsets.UTF_8), SecretCipher.ASSISTANT_KEYS));
    }
}
