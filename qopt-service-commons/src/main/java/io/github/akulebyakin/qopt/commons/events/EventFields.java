package io.github.akulebyakin.qopt.commons.events;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Validation shared by the compact constructors of the event records. */
final class EventFields {

    private EventFields() {
    }

    static void requireEnvelope(UUID eventId, int schemaVersion, Instant occurredAt) {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (schemaVersion < 1) {
            throw new IllegalArgumentException("schemaVersion must be at least 1: " + schemaVersion);
        }
    }

    static void requireId(String name, long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + id);
        }
    }
}
