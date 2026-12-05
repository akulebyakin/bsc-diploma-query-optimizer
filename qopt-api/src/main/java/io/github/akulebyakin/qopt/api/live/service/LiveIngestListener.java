package io.github.akulebyakin.qopt.api.live.service;

import io.github.akulebyakin.qopt.api.messaging.EventCodec;
import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;
import io.github.akulebyakin.qopt.commons.events.Topics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Ingestion step of the live telemetry: reads {@code qopt.ingest.batch-received} (published by {@code qopt-ingest}
 * after the batch was committed; contract unchanged) in its own consumer group {@value #GROUP}. The worker reads the
 * same topic in its group {@code qopt-worker}; separate groups each get every record, so this listener never takes a
 * record away from the automatic analysis. All {@code qopt-api} replicas share {@value #GROUP}, so each record is
 * handled once and {@link LiveFanOut} reaches the streams of every replica.
 *
 * <p>A new group starts at the end of the topic ({@code auto.offset.reset=latest}): live telemetry needs no history,
 * and the windows are seeded from the database. A failure is counted and logged, never retried and never sent to the
 * dead-letter topic (which belongs to the worker's handling of this topic): the database keeps the batch and the next
 * periodic snapshot shows it.
 */
@Component
public class LiveIngestListener {

    /** Consumer group of the live telemetry; never the worker's group. */
    public static final String GROUP = "qopt-api-live";

    private static final Logger log = LoggerFactory.getLogger(LiveIngestListener.class);

    private final EventCodec codec;
    private final LiveIngestService live;
    private final LiveMetrics metrics;

    public LiveIngestListener(EventCodec codec, LiveIngestService live, LiveMetrics metrics) {
        this.codec = codec;
        this.live = live;
        this.metrics = metrics;
    }

    @KafkaListener(id = "qopt-api-live-ingest", groupId = GROUP, topics = Topics.INGEST_BATCH_RECEIVED,
            properties = "auto.offset.reset=latest", autoStartup = "${qopt.live.enabled:true}")
    public void batchReceived(String value) {
        try {
            live.batchReceived(codec.decode(value, IngestBatchReceived.class));
        } catch (RuntimeException e) {
            metrics.event(LiveMetrics.Result.FAILED);
            log.warn("Live telemetry event not handled ({})", e.getClass().getSimpleName());
        }
    }
}
