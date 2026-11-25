package io.github.akulebyakin.qopt.ingest.config;

import java.time.Duration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the ingest service, validated at start-up: the service refuses to start with an invalid value.
 * Every value can be set through an environment variable (application.yml, qopt-ingest/README.md).
 *
 * @param maxBodySize   maximum request body ({@code QOPT_INGEST_MAX_BODY_SIZE}); larger requests get 400
 * @param maxStatements maximum statements in one batch ({@code QOPT_INGEST_MAX_STATEMENTS}); more get 400
 * @param keyCache      cache of key digest to project (ADR 0022)
 * @param topics        Kafka topics this service creates at start-up (ADR 0018)
 */
@Validated
@ConfigurationProperties("qopt.ingest")
public record IngestProperties(
        @NotNull @DefaultValue("8MB") DataSize maxBodySize,
        @Min(1) @Max(1_000_000) @DefaultValue("5000") int maxStatements,
        @NotNull @Valid @DefaultValue KeyCache keyCache,
        @NotNull @Valid @DefaultValue TopicSettings topics) {

    /** The body is read into one array, so the limit must fit into an int. */
    @AssertTrue(message = "must be between 1 byte and 2 GB")
    public boolean isMaxBodySizeInRange() {
        return maxBodySize == null || (maxBodySize.toBytes() >= 1 && maxBodySize.toBytes() < Integer.MAX_VALUE);
    }

    /**
     * @param ttl time to live of a cached entry ({@code QOPT_INGEST_KEY_CACHE_TTL}); the fallback when a key-rotation
     *            event is lost (proposal 10 minutes, ADR 0022)
     */
    public record KeyCache(@NotNull @DefaultValue("10m") Duration ttl) {

        @AssertTrue(message = "ttl must be positive")
        public boolean isTtlPositive() {
            return ttl == null || ttl.isPositive();
        }
    }

    /**
     * @param partitions partitions of each topic created by this service ({@code QOPT_KAFKA_TOPIC_PARTITIONS})
     * @param replicas   replication factor ({@code QOPT_KAFKA_TOPIC_REPLICAS}); 1 on the single-broker VM
     */
    public record TopicSettings(
            @Min(1) @DefaultValue("1") int partitions,
            @Min(1) @Max(Short.MAX_VALUE) @DefaultValue("1") int replicas) {
    }
}
