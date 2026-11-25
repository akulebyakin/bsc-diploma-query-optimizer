package io.github.akulebyakin.qopt.commons.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class TopicsTest {

    @Test
    void topicNamesAreDistinctAndFollowTheNamingRule() {
        assertThat(Topics.ALL).doesNotHaveDuplicates().hasSize(6)
                .allMatch(t -> t.matches("qopt\\.[a-z]+\\.[a-z]+(-[a-z]+)*"));
    }

    @Test
    void deadLetterTopicAddsTheSuffix() {
        assertThat(Topics.deadLetter(Topics.VERIFICATION_REQUESTED)).isEqualTo("qopt.verification.requested.DLT");
    }

    @Test
    void deadLetterTopicOfAnUnknownTopicIsRejected() {
        assertThatThrownBy(() -> Topics.deadLetter("qopt.unknown.topic"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("qopt.unknown.topic");
    }
}
