package io.github.akulebyakin.qopt.api.verification.persistence;

/**
 * What the API stores when it queues a verification (columns of {@code verification_run} it inserts).
 *
 * @param projectId         project of the suggestion and the snapshot (composite foreign keys)
 * @param recommendationId  the suggestion to verify
 * @param snapshotId        database copy to restore
 * @param requestedByUserId the signed-in user; null for a request without a platform user
 * @param repetitions       measured runs per variant (10 to 50)
 * @param warmupRuns        warm-up runs per variant (ADR 0005)
 * @param orderSeed         seed of the interleaved order
 * @param synthesisSeed     seed of the parameter synthesis
 */
public record QueuedRun(long projectId, long recommendationId, long snapshotId, Long requestedByUserId,
        int repetitions, int warmupRuns, long orderSeed, long synthesisSeed) {
}
