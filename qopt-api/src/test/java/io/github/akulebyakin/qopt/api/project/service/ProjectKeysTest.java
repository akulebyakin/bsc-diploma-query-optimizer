package io.github.akulebyakin.qopt.api.project.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ProjectKeysTest {

    @Test
    void keysAre43Base64UrlCharactersAndDiffer() {
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            String key = ProjectKeys.generate();
            assertThat(key).hasSize(ProjectKeys.KEY_LENGTH).matches("[A-Za-z0-9_-]+");
            keys.add(key);
        }
        assertThat(keys).hasSize(100);
    }

    @Test
    void theDigestIsSha256OfTheUtf8Bytes() throws Exception {
        String key = ProjectKeys.generate();

        assertThat(ProjectKeys.sha256(key))
                .hasSize(32)
                .isEqualTo(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void theHintIsTheLastFourCharacters() {
        assertThat(ProjectKeys.hint("abcdefgh")).isEqualTo("efgh");
    }
}
