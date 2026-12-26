package io.github.akulebyakin.qopt.api.live.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.live.persistence.LiveIngestReads;
import io.github.akulebyakin.qopt.api.live.persistence.LiveIngestReads.BatchRow;
import io.github.akulebyakin.qopt.api.live.persistence.LiveIngestReads.Totals;
import io.github.akulebyakin.qopt.api.live.service.LiveSnapshot.EndpointTime;
import io.github.akulebyakin.qopt.api.live.service.LiveWindow.Counts;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * Live ingest telemetry of a project ({@code docs/realtime/README.md}): cumulative counts and the statement time per
 * endpoint from the database, sliding windows of counts from {@link LiveWindow}. Processing step of the event path: for every {@code IngestBatchReceived} the
 * batch is added to the window and the new snapshot is handed to {@link LiveFanOut}, which reaches the open streams of
 * every replica. Not real-time and not touched here: analysis, problems, suggestions and verification.
 */
@Service
public class LiveIngestService {

    private static final Logger log = LoggerFactory.getLogger(LiveIngestService.class);

    private final LiveIngestReads reads;
    private final LiveWindow window;
    private final LiveFanOut fanOut;
    private final LiveMetrics metrics;
    private final Clock clock;

    public LiveIngestService(LiveIngestReads reads, LiveWindow window, LiveFanOut fanOut, LiveMetrics metrics,
            Clock clock) {
        this.reads = reads;
        this.window = window;
        this.fanOut = fanOut;
        this.metrics = metrics;
        this.clock = clock;
    }

    /**
     * The current snapshot (operation {@code getLiveIngest}, the first and the periodic events of a stream).
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown project
     */
    public LiveSnapshot snapshot(long projectId) {
        Totals totals = reads.totals(projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "no project " + projectId));
        Instant now = clock.instant();
        return snapshot(projectId, totals, counts(projectId, now), endpoints(projectId, now),
                requests(projectId, now), now, null);
    }

    /**
     * Handles one {@code IngestBatchReceived}: the rows were committed before the event was published (ADR 0018), so
     * the batch and the totals are read from the database, the batch is added to the window and the snapshot is
     * published to every replica. A batch that is not found (another project, or a test record) publishes nothing.
     */
    public void batchReceived(IngestBatchReceived event) {
        long projectId = event.projectId();
        BatchRow batch = reads.batch(projectId, event.batchId()).orElse(null);
        Totals totals = batch == null ? null : reads.totals(projectId).orElse(null);
        if (batch == null || totals == null) {
            metrics.event(LiveMetrics.Result.UNKNOWN_BATCH);
            log.info("Live telemetry: batch {} of project {} not found; nothing published", event.batchId(),
                    projectId);
            return;
        }
        Instant now = clock.instant();
        window.record(projectId, batch, now);
        LiveSnapshot snapshot = snapshot(projectId, totals, window.counts(projectId, now), endpoints(projectId, now),
                requests(projectId, now), now, batch.id());
        fanOut.publish(snapshot);
        metrics.event(LiveMetrics.Result.PUBLISHED);
        metrics.publishDelay(Duration.between(batch.receivedAt(), now));
    }

    /** Windows from Redis; from the database when Redis fails, so the figures stay correct but are not shared. */
    private Counts counts(long projectId, Instant now) {
        try {
            return window.counts(projectId, now);
        } catch (DataAccessException e) {
            log.warn("Live window of project {} read from the database: Redis failed ({})", projectId,
                    e.getClass().getSimpleName());
            return LiveWindow.countsOf(reads.receivedSince(projectId, now.minus(LiveWindow.RETAINED)), now);
        }
    }

    /**
     * Statement time per endpoint over the five-minute window, read from the database on every snapshot: the rows
     * are committed before the event is published, so the batch that caused the snapshot is included.
     */
    private List<EndpointTime> endpoints(long projectId, Instant now) {
        return reads.endpointLatency(projectId, now.minus(LiveWindow.RETAINED), LiveSnapshot.ENDPOINT_LIMIT).stream()
                .map(e -> new EndpointTime(e.name(), e.statements(), e.requests(), e.meanDurationNs(),
                        e.p95DurationNs()))
                .toList();
    }

    private long requests(long projectId, Instant now) {
        return reads.requestsSince(projectId, now.minus(Duration.ofMinutes(1)));
    }

    private static LiveSnapshot snapshot(long projectId, Totals totals, Counts counts, List<EndpointTime> endpoints,
            long lastMinuteRequests, Instant now, Long causeBatchId) {
        return new LiveSnapshot(projectId, now, totals.statements(), totals.batches(), totals.endpoints(),
                totals.lastReceivedAt(), causeBatchId != null ? causeBatchId : counts.newestBatchId(),
                counts.lastMinute(), counts.lastFiveMinutes(), endpoints, lastMinuteRequests);
    }
}
