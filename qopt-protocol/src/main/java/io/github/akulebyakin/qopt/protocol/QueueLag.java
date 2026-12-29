package io.github.akulebyakin.qopt.protocol;

import java.util.Objects;

/**
 * Messages of a Kafka topic that a consumer group of the application has not read yet (ADR 0113). It covers only the
 * partitions of the sending instance, as of their last fetch.
 *
 * @param group    consumer group
 * @param topic    topic
 * @param messages messages behind the end of the topic
 */
public record QueueLag(String group, String topic, long messages) {

    public QueueLag {
        Objects.requireNonNull(group, "group");
        Objects.requireNonNull(topic, "topic");
        if (messages < 0) {
            throw new IllegalArgumentException("messages must not be negative");
        }
    }
}
