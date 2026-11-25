package io.github.akulebyakin.qopt.commons.events;

import java.time.Instant;
import java.util.UUID;

/** A collector batch was stored by the ingest service; the worker decides whether to run an automatic analysis. */
public record IngestBatchReceived(UUID eventId, int schemaVersion, Instant occurredAt,
        long projectId, long batchId)
        implements QoptEvent {

    public IngestBatchReceived {
        EventFields.requireEnvelope(eventId, schemaVersion, occurredAt);
        EventFields.requireId("projectId", projectId);
        EventFields.requireId("batchId", batchId);
    }

    /** A new event with a random ID and the current schema version. */
    public static IngestBatchReceived of(Instant occurredAt, long projectId, long batchId) {
        return new IngestBatchReceived(UUID.randomUUID(), CURRENT_SCHEMA_VERSION, occurredAt, projectId,
                batchId);
    }

    @Override
    public String topic() {
        return Topics.INGEST_BATCH_RECEIVED;
    }
}
