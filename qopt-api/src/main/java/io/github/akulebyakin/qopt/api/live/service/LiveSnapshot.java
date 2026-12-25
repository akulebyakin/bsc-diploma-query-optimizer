package io.github.akulebyakin.qopt.api.live.service;

import java.time.Instant;
import java.util.List;

/**
 * Live ingest telemetry of a project at {@code generatedAt} (operation {@code getLiveIngest}, events of
 * {@code streamLiveIngest}).
 *
 * @param lastReceivedAt  when the newest batch was stored, {@code null} before the first
 * @param lastBatchId     id of the batch whose arrival caused this snapshot, or of the newest batch in the window;
 *                        {@code null} when the window is empty and no batch caused it
 * @param lastMinute      batches and statements received in the minute before {@code generatedAt}
 * @param lastFiveMinutes the same for five minutes
 * @param slowestEndpoints statement time per endpoint over the five-minute window, highest 95th percentile first, at
 *                        most {@link #ENDPOINT_LIMIT}
 * @param lastMinuteRequests HTTP requests that started in the minute before {@code generatedAt}
 */
public record LiveSnapshot(long projectId, Instant generatedAt, long totalStatements, long totalBatches,
        long endpoints, Instant lastReceivedAt, Long lastBatchId, WindowCounts lastMinute,
        WindowCounts lastFiveMinutes, List<EndpointTime> slowestEndpoints, Long lastMinuteRequests) {

    /** Endpoints listed in a snapshot: the card shows a short list, and the event stays small. */
    public static final int ENDPOINT_LIMIT = 5;

    public LiveSnapshot {
        // null: a snapshot published by a replica of the previous version during a rolling update
        slowestEndpoints = slowestEndpoints == null ? List.of() : List.copyOf(slowestEndpoints);
        lastMinuteRequests = lastMinuteRequests == null ? Long.valueOf(0) : lastMinuteRequests;
    }

    /**
     * Statement time of one endpoint in the five-minute window.
     *
     * @param name           HTTP method and route template, e.g. {@code GET /owners/{id}}
     * @param statements     statements of the endpoint in the window
     * @param requests       distinct request ids among them
     * @param meanDurationNs mean statement time in nanoseconds
     * @param p95DurationNs  95th percentile of the statement time in nanoseconds (interpolated)
     */
    public record EndpointTime(String name, long statements, long requests, double meanDurationNs,
            double p95DurationNs) {
    }

    /** Batches and statements in a window of {@code seconds}. */
    public record WindowCounts(long seconds, long batches, long statements) {

        /** Mean statements per second over the window. */
        public double statementsPerSecond() {
            return seconds == 0 ? 0 : (double) statements / seconds;
        }
    }
}
