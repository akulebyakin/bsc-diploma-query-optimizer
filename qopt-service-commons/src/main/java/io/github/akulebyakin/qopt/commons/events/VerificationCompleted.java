package io.github.akulebyakin.qopt.commons.events;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

/** A verification reached a final status; the API evicts its cached lists. */
public record VerificationCompleted(UUID eventId, int schemaVersion, Instant occurredAt,
        long projectId, long verificationId, VerificationStatus status)
        implements QoptEvent {

    public VerificationCompleted {
        EventFields.requireEnvelope(eventId, schemaVersion, occurredAt);
        EventFields.requireId("projectId", projectId);
        EventFields.requireId("verificationId", verificationId);
        Objects.requireNonNull(status, "status");
        if (status == VerificationStatus.QUEUED || status == VerificationStatus.RUNNING) {
            throw new IllegalArgumentException("not a final status: " + status);
        }
    }

    /** A new event with a random ID and the current schema version. */
    public static VerificationCompleted of(Instant occurredAt, long projectId, long verificationId,
            VerificationStatus status) {
        return new VerificationCompleted(UUID.randomUUID(), CURRENT_SCHEMA_VERSION, occurredAt, projectId,
                verificationId, status);
    }

    @Override
    public String topic() {
        return Topics.VERIFICATION_COMPLETED;
    }
}
