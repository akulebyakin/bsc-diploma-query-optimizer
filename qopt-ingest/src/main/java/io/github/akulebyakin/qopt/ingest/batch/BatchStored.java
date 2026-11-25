package io.github.akulebyakin.qopt.ingest.batch;

import java.time.Instant;

/**
 * Application event raised inside the storing transaction; {@link BatchEventPublisher} turns it into the Kafka event
 * {@code IngestBatchReceived} once the transaction has committed (ADR 0018).
 *
 * @param projectId  project the batch belongs to
 * @param batchId    id of the stored {@code ingest_batch} row
 * @param receivedAt when the service received the batch
 */
public record BatchStored(long projectId, long batchId, Instant receivedAt) {
}
