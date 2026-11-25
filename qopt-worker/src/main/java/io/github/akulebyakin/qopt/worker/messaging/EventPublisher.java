package io.github.akulebyakin.qopt.worker.messaging;

import io.github.akulebyakin.qopt.commons.events.QoptEvent;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes the worker's events after the rows they name were committed (ADR 0018); the key is the project ID. A
 * failed publish is logged and counted in {@code qopt_events_publish_failures_total} and not retried: the database
 * stays the source of truth, and the API reads it on the next request.
 */
@Component
public class EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(EventPublisher.class);

    private final KafkaTemplate<String, String> kafka;
    private final EventCodec codec;
    private final Counter failures;

    EventPublisher(KafkaTemplate<String, String> kafka, EventCodec codec, MeterRegistry meters) {
        this.kafka = kafka;
        this.codec = codec;
        this.failures = Counter.builder("qopt.events.publish.failures")
                .description("Events that could not be published to Kafka")
                .tag("service", "qopt-worker")
                .register(meters);
    }

    public void publish(QoptEvent event) {
        try {
            kafka.send(event.topic(), String.valueOf(event.projectId()), codec.encode(event))
                    .whenComplete((result, error) -> {
                        if (error != null) {
                            failed(event, error);
                        }
                    });
        } catch (RuntimeException e) {
            // e.g. no broker metadata within max.block.ms
            failed(event, e);
        }
    }

    private void failed(QoptEvent event, Throwable error) {
        failures.increment();
        log.warn("Publishing {} {} for project {} failed: {}", event.getClass().getSimpleName(), event.eventId(),
                event.projectId(), error.getMessage());
    }
}
