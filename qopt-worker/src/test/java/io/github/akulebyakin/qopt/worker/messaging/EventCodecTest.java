package io.github.akulebyakin.qopt.worker.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import io.github.akulebyakin.qopt.commons.events.VerificationCompleted;
import io.github.akulebyakin.qopt.commons.events.VerificationRequested;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;

/** JSON form of the events: round trip, and records the worker must not retry. */
class EventCodecTest {

    private final EventCodec codec = new EventCodec(JsonMapper.builder().build());

    @Test
    void eventsRoundTrip() {
        VerificationCompleted event = VerificationCompleted.of(Instant.parse("2026-11-25T10:00:00Z"), 3, 41,
                VerificationStatus.DONE);
        assertThat(codec.decode(codec.encode(event), VerificationCompleted.class)).isEqualTo(event);
        assertThat(codec.encode(event)).contains("\"verificationId\":41").doesNotContain("@class");
    }

    @Test
    void badJsonMissingFieldsAndEmptyRecordsAreUnreadable() {
        assertThatThrownBy(() -> codec.decode("{oops", VerificationRequested.class))
                .isInstanceOf(UnreadableEventException.class);
        assertThatThrownBy(() -> codec.decode("{\"projectId\": 1}", VerificationRequested.class))
                .isInstanceOf(UnreadableEventException.class).hasMessageContaining("VerificationRequested");
        assertThatThrownBy(() -> codec.decode(null, VerificationRequested.class))
                .isInstanceOf(UnreadableEventException.class);
        assertThatThrownBy(() -> codec.decode("null", VerificationRequested.class))
                .isInstanceOf(UnreadableEventException.class);
    }

    @Test
    void newerSchemaVersionIsUnreadable() {
        String newer = codec.encode(new VerificationRequested(UUID.randomUUID(), 2, Instant.now(), 1, 2));
        assertThatThrownBy(() -> codec.decode(newer, VerificationRequested.class))
                .isInstanceOf(UnreadableEventException.class).hasMessageContaining("schema version 2");
    }
}
