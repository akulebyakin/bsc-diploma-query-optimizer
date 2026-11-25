package io.github.akulebyakin.qopt.commons.events;

import java.time.Instant;
import java.util.UUID;

/** The access key of a project was replaced; the ingest service evicts the cached key digest at once. */
public record ProjectKeyRotated(UUID eventId, int schemaVersion, Instant occurredAt,
        long projectId)
        implements QoptEvent {

    public ProjectKeyRotated {
        EventFields.requireEnvelope(eventId, schemaVersion, occurredAt);
        EventFields.requireId("projectId", projectId);
    }

    /** A new event with a random ID and the current schema version. */
    public static ProjectKeyRotated of(Instant occurredAt, long projectId) {
        return new ProjectKeyRotated(UUID.randomUUID(), CURRENT_SCHEMA_VERSION, occurredAt, projectId);
    }

    @Override
    public String topic() {
        return Topics.PROJECT_KEY_ROTATED;
    }
}
