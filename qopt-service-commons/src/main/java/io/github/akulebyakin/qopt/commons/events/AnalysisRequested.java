package io.github.akulebyakin.qopt.commons.events;

import java.time.Instant;
import java.util.UUID;

/** An analysis of the project was requested through the API (experiment scripts). */
public record AnalysisRequested(UUID eventId, int schemaVersion, Instant occurredAt,
        long projectId)
        implements QoptEvent {

    public AnalysisRequested {
        EventFields.requireEnvelope(eventId, schemaVersion, occurredAt);
        EventFields.requireId("projectId", projectId);
    }

    /** A new event with a random ID and the current schema version. */
    public static AnalysisRequested of(Instant occurredAt, long projectId) {
        return new AnalysisRequested(UUID.randomUUID(), CURRENT_SCHEMA_VERSION, occurredAt, projectId);
    }

    @Override
    public String topic() {
        return Topics.ANALYSIS_REQUESTED;
    }
}
