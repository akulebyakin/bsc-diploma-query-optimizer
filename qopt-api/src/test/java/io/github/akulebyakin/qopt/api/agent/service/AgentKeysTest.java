package io.github.akulebyakin.qopt.api.agent.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The format of agent keys (ADR 0063). */
class AgentKeysTest {

    @Test
    void aKeyIsPrefixedRandomAndStoredAsDigest() {
        String key = AgentKeys.generate();
        assertThat(key).startsWith("qak_").hasSize(47);
        assertThat(AgentKeys.looksLikeKey(key)).isTrue();
        assertThat(AgentKeys.generate()).isNotEqualTo(key);
        assertThat(AgentKeys.sha256(key)).hasSize(32).isEqualTo(AgentKeys.sha256(key));
        assertThat(AgentKeys.hint(key)).isEqualTo(key.substring(43));
    }

    @Test
    void otherCredentialsAreNoKeys() {
        assertThat(AgentKeys.looksLikeKey(null)).isFalse();
        assertThat(AgentKeys.looksLikeKey("qak_short")).isFalse();
        assertThat(AgentKeys.looksLikeKey("eyJhbGciOiJSUzI1NiJ9.e30.sig")).isFalse();
        assertThat(AgentKeys.looksLikeKey("qak_" + "!".repeat(43))).isFalse();
    }
}
