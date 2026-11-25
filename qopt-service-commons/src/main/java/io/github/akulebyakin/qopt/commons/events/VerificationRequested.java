package io.github.akulebyakin.qopt.commons.events;

import java.time.Instant;
import java.util.UUID;

/**
 * A verification was queued through the API; the worker claims it, and the row in {@code verification_run} decides
 * whether there is anything to claim.
 */
public record VerificationRequested(UUID eventId, int schemaVersion, Instant occurredAt,
        long projectId, long verificationId)
        implements QoptEvent {

    public VerificationRequested {
        EventFields.requireEnvelope(eventId, schemaVersion, occurredAt);
        EventFields.requireId("projectId", projectId);
        EventFields.requireId("verificationId", verificationId);
    }

    /** A new event with a random ID and the current schema version. */
    public static VerificationRequested of(Instant occurredAt, long projectId, long verificationId) {
        return new VerificationRequested(UUID.randomUUID(), CURRENT_SCHEMA_VERSION, occurredAt, projectId,
                verificationId);
    }

    @Override
    public String topic() {
        return Topics.VERIFICATION_REQUESTED;
    }
}
