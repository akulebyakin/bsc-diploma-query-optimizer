package io.github.akulebyakin.qopt.ingest.key;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HexFormat;

import org.junit.jupiter.api.Test;

class ProjectKeysTest {

    @Test
    void knownSha256Vector() {
        // SHA-256("abc"), FIPS 180-2 test vector
        assertThat(HexFormat.of().formatHex(ProjectKeys.sha256("abc")))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(ProjectKeys.digestHex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void wellFormedKeysAre43Base64UrlCharacters() {
        assertThat(ProjectKeys.isWellFormed("Az09-_".repeat(7) + "x")).isTrue();
        assertThat(ProjectKeys.isWellFormed(null)).isFalse();
        assertThat(ProjectKeys.isWellFormed("")).isFalse();
        assertThat(ProjectKeys.isWellFormed("a".repeat(42))).isFalse();
        assertThat(ProjectKeys.isWellFormed("a".repeat(44))).isFalse();
        assertThat(ProjectKeys.isWellFormed("+".repeat(43))).isFalse();
        assertThat(ProjectKeys.isWellFormed("a".repeat(42) + "=")).isFalse();
        assertThat(ProjectKeys.isWellFormed("a".repeat(42) + "{")).isFalse();
        assertThat(ProjectKeys.isWellFormed("a".repeat(42) + "@")).isFalse();
        assertThat(ProjectKeys.isWellFormed("a".repeat(42) + "[")).isFalse();
        assertThat(ProjectKeys.isWellFormed("a".repeat(42) + "/")).isFalse();
        assertThat(ProjectKeys.isWellFormed("a".repeat(42) + ":")).isFalse();
    }
}
