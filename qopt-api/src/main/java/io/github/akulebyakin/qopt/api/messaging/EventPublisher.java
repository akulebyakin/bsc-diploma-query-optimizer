package io.github.akulebyakin.qopt.api.messaging;

import io.github.akulebyakin.qopt.commons.events.QoptEvent;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Publishes the API's events to Kafka after the transaction that wrote their rows committed (ADR 0018). A service
 * calls {@link #publishAfterCommit(QoptEvent)} inside its transaction; the event is sent once the transaction has
 * committed and dropped when it rolls back. Outside a transaction it is sent at once. The send runs on the request
 * thread, so the record carries the trace context of the HTTP request.
 *
 * <p>The database stays the source of truth: a failed publish is logged and counted in
 * {@code qopt_events_publish_failures_total}, the request still succeeds and is not retried. The worker's sweep picks
 * up a verification whose event was lost.
 */
@Component
public class EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(EventPublisher.class);

    private final ApplicationEventPublisher applicationEvents;
    private final KafkaTemplate<String, QoptEvent> kafka;
    private final MeterRegistry meters;

    EventPublisher(ApplicationEventPublisher applicationEvents, KafkaTemplate<String, QoptEvent> kafka,
            MeterRegistry meters) {
        this.applicationEvents = applicationEvents;
        this.kafka = kafka;
        this.meters = meters;
    }

    /** Sends the event after the current transaction commits (at once without a transaction). */
    public void publishAfterCommit(QoptEvent event) {
        applicationEvents.publishEvent(new Committed(event));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void send(Committed committed) {
        QoptEvent event = committed.event();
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
        Counter.builder("qopt.events.publish.failures")
                .description("Events that could not be published to Kafka")
                .tag("service", "qopt-api")
                .tag("topic", event.topic())
                .register(meters)
                .increment();
        log.warn("Event not published: topic={} project={} event={} ({})", event.topic(), event.projectId(),
                event.eventId(), failure.getClass().getSimpleName());
    }

    /** Application event that carries a Kafka event to the after-commit listener. */
    record Committed(QoptEvent event) {
    }
}
