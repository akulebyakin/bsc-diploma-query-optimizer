package io.github.akulebyakin.qopt.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Topics this service creates at start-up if they are missing ({@code qopt.kafka.*}); broker, serializers and
 * producer settings are standard {@code spring.kafka.*} properties.
 *
 * @param partitions partitions of each topic (1 on the single-broker VM)
 * @param replicas   replication factor (1 on the single-broker VM)
 */
@ConfigurationProperties("qopt.kafka")
public record KafkaTopicsProperties(@DefaultValue("1") int partitions, @DefaultValue("1") short replicas) {

    public KafkaTopicsProperties {
        if (partitions < 1 || replicas < 1) {
            throw new IllegalArgumentException("qopt.kafka.partitions and qopt.kafka.replicas must be at least 1");
        }
    }
}
