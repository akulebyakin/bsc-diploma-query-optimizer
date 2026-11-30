package io.github.akulebyakin.qopt.api.verification.persistence;

import java.math.BigDecimal;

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
 * @param latencyMs         latency the worker adds before every replayed statement, a model of the network
 *                          (ADR 0005, ADR 0035)
 */
public record QueuedRun(long projectId, long recommendationId, long snapshotId, Long requestedByUserId,
        int repetitions, int warmupRuns, long orderSeed, long synthesisSeed, BigDecimal latencyMs) {

    public QueuedRun {
        if (latencyMs == null || latencyMs.signum() < 0) {
            throw new IllegalArgumentException("latency must be zero or positive");
        }
    }
}
