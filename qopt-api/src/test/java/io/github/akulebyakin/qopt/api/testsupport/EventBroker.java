package io.github.akulebyakin.qopt.api.testsupport;

import org.testcontainers.kafka.KafkaContainer;

/** Kafka (KRaft, one broker) for the events of step B10 (ADR 0018). One container per test JVM. */
public final class EventBroker {

    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.1");

    static {
        KAFKA.start();
    }

    private EventBroker() {
    }

    public static String bootstrapServers() {
        return KAFKA.getBootstrapServers();
    }
}
