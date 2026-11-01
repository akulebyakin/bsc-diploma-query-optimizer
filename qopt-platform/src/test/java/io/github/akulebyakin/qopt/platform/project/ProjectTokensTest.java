package io.github.akulebyakin.qopt.platform.project;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ProjectTokensTest {

    @Test
    void tokenIs32RandomBytesInBase64Url() {
        String token = ProjectTokens.generate();
        assertThat(token).hasSize(ProjectTokens.TOKEN_LENGTH).matches("[A-Za-z0-9_-]+");
        assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
        assertThat(ProjectTokens.isWellFormed(token)).isTrue();
    }

    @Test
    void tokensDoNotRepeat() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            tokens.add(ProjectTokens.generate());
        }
        assertThat(tokens).hasSize(1000);
    }

    @Test
    void digestIsSha256AndMatchesOnlyTheSameToken() {
        String token = ProjectTokens.generate();
        byte[] digest = ProjectTokens.sha256(token);
        assertThat(digest).hasSize(32);
        assertThat(ProjectTokens.matches(token, digest)).isTrue();
        assertThat(ProjectTokens.matches(ProjectTokens.generate(), digest)).isFalse();
    }

    @Test
    void knownSha256Vector() {
        // SHA-256("abc"), FIPS 180-2 test vector
        assertThat(java.util.HexFormat.of().formatHex(ProjectTokens.sha256("abc")))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void malformedTokensAreRecognisedWithoutHashing() {
        assertThat(ProjectTokens.isWellFormed(null)).isFalse();
        assertThat(ProjectTokens.isWellFormed("")).isFalse();
        assertThat(ProjectTokens.isWellFormed("a".repeat(42))).isFalse();
        assertThat(ProjectTokens.isWellFormed("a".repeat(44))).isFalse();
        assertThat(ProjectTokens.isWellFormed("+".repeat(43))).isFalse();
    }
}
