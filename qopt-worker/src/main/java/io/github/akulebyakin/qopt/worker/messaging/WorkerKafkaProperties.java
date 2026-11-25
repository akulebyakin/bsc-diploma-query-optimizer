package io.github.akulebyakin.qopt.worker.messaging;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Kafka settings of the worker ({@code qopt.worker.kafka.*}); broker, serializers, {@code max.poll.records} and the
 * poll interval are standard {@code spring.kafka.*} properties in {@code qopt-worker.yml}.
 *
 * @param listenersEnabled start the listeners (tests switch them off where they run jobs themselves)
 * @param partitions       partitions of the topics the worker creates (and of their dead-letter topics)
 * @param replicas         replication factor of those topics (1 on the single-broker VM)
 * @param retries          retries of a failed record before it goes to its dead-letter topic
 * @param retryInterval    pause between those retries
 */
@ConfigurationProperties("qopt.worker.kafka")
public record WorkerKafkaProperties(
        @DefaultValue("true") boolean listenersEnabled,
        @DefaultValue("1") int partitions,
        @DefaultValue("1") short replicas,
        @DefaultValue("2") int retries,
        @DefaultValue("1s") Duration retryInterval) {

    public WorkerKafkaProperties {
        if (partitions < 1 || replicas < 1) {
            throw new IllegalArgumentException("qopt.worker.kafka.partitions and replicas must be at least 1");
        }
        if (retries < 0 || retryInterval == null || retryInterval.isNegative()) {
            throw new IllegalArgumentException("qopt.worker.kafka.retries and retry-interval must not be negative");
        }
    }
}
