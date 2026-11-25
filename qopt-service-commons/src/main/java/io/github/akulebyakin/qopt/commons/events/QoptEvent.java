package io.github.akulebyakin.qopt.commons.events;

import java.time.Instant;
import java.util.UUID;

/**
 * An event published to Kafka after the producing service committed its rows (ADR 0018). The database is the source
 * of truth: an event names what changed, the consumer reads the rows. Every event carries the same envelope fields;
 * the project ID is the record key, so events of one project stay in order.
 */
public sealed interface QoptEvent permits IngestBatchReceived, AnalysisRequested, AnalysisCompleted,
        VerificationRequested, VerificationCompleted, ProjectKeyRotated {

    /** Schema version written by this code; a consumer rejects a version it does not know. */
    int CURRENT_SCHEMA_VERSION = 1;

    /** Unique per published event; consumers use it to recognise a redelivery. */
    UUID eventId();

    /** Version of the record layout, starting at 1. */
    int schemaVersion();

    /** When the producing service committed the change. */
    Instant occurredAt();

    /** Project the event belongs to; also the Kafka record key. */
    long projectId();

    /** Topic the event is published to ({@link Topics}). */
    String topic();
}
