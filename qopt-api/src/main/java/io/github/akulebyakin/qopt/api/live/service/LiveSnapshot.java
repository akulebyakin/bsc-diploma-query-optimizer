package io.github.akulebyakin.qopt.api.live.service;

import java.time.Instant;

/**
 * Live ingest telemetry of a project at {@code generatedAt} (operation {@code getLiveIngest}, events of
 * {@code streamLiveIngest}).
 *
 * @param lastReceivedAt  when the newest batch was stored, {@code null} before the first
 * @param lastBatchId     id of the batch whose arrival caused this snapshot, or of the newest batch in the window;
 *                        {@code null} when the window is empty and no batch caused it
 * @param lastMinute      batches and statements received in the minute before {@code generatedAt}
 * @param lastFiveMinutes the same for five minutes
 */
public record LiveSnapshot(long projectId, Instant generatedAt, long totalStatements, long totalBatches,
        long endpoints, Instant lastReceivedAt, Long lastBatchId, WindowCounts lastMinute,
        WindowCounts lastFiveMinutes) {

    /** Batches and statements in a window of {@code seconds}. */
    public record WindowCounts(long seconds, long batches, long statements) {

        /** Mean statements per second over the window. */
        public double statementsPerSecond() {
            return seconds == 0 ? 0 : (double) statements / seconds;
        }
    }
}
