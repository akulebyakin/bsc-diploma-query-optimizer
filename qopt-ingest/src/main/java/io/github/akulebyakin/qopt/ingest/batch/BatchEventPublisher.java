package io.github.akulebyakin.qopt.ingest.batch;

import io.github.akulebyakin.qopt.commons.events.IngestBatchReceived;
import io.github.akulebyakin.qopt.commons.events.QoptEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Publishes {@code IngestBatchReceived} after the batch transaction committed (ADR 0018). The database stays the
 * source of truth: a failed publish is counted ({@code qopt_events_publish_failures_total}) and logged, the request
 * still succeeds, and there is no retry loop in the request; the worker's automatic analysis picks the batch up with
 * the next event or the next analysis. The record key is the project ID, so events of one project stay in order.
 */
@Component
class BatchEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(BatchEventPublisher.class);

    private final KafkaTemplate<String, QoptEvent> kafka;
    private final IngestMetrics metrics;

    BatchEventPublisher(KafkaTemplate<String, QoptEvent> kafka, IngestMetrics metrics) {
        this.kafka = kafka;
        this.metrics = metrics;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void publish(BatchStored stored) {
        IngestBatchReceived event = IngestBatchReceived.of(stored.receivedAt(), stored.projectId(), stored.batchId());
        try {
            kafka.send(event.topic(), Long.toString(event.projectId()), event)
                    .whenComplete((result, failure) -> {
                        if (failure != null) {
                            failed(event, failure);
                        }
                    });
        } catch (RuntimeException e) {
            // send() itself throws when the broker metadata is not available within max.block.ms
            failed(event, e);
        }
    }

    private void failed(QoptEvent event, Throwable failure) {
        metrics.publishFailed(event.topic());
        log.warn("Event not published: topic={} project={} event={} ({})", event.topic(), event.projectId(),
                event.eventId(), failure.getClass().getSimpleName());
    }
}
