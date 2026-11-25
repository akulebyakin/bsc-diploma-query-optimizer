package io.github.akulebyakin.qopt.commons.events;

import java.time.Instant;
import java.util.UUID;

/** The worker finished an analysis run; the API evicts its cached lists. */
public record AnalysisCompleted(UUID eventId, int schemaVersion, Instant occurredAt,
        long projectId, long analysisRunId)
        implements QoptEvent {

    public AnalysisCompleted {
        EventFields.requireEnvelope(eventId, schemaVersion, occurredAt);
        EventFields.requireId("projectId", projectId);
        EventFields.requireId("analysisRunId", analysisRunId);
    }

    /** A new event with a random ID and the current schema version. */
    public static AnalysisCompleted of(Instant occurredAt, long projectId, long analysisRunId) {
        return new AnalysisCompleted(UUID.randomUUID(), CURRENT_SCHEMA_VERSION, occurredAt, projectId,
                analysisRunId);
    }

    @Override
    public String topic() {
        return Topics.ANALYSIS_COMPLETED;
    }
}
