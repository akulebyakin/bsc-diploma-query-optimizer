package io.github.akulebyakin.qopt.collector;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Collector settings; the starters bind them from {@code qopt.*} properties.
 *
 * @param collectorUrl   base URL of the platform, e.g. {@code http://localhost:8080}; the ingest path is appended
 * @param token          project token sent as {@code Authorization: Bearer <token>}
 * @param appName        application name reported in every batch
 * @param appPackages    packages whose frames count as application code (US1.2)
 * @param queueCapacity  maximum number of events waiting to be sent; further events are dropped and counted
 * @param batchSize      maximum number of events per batch
 * @param flushInterval  maximum time an event waits before its batch is sent
 * @param connectTimeout HTTP connect timeout
 * @param requestTimeout HTTP request timeout
 */
public record CollectorConfig(
        URI collectorUrl,
        String token,
        String appName,
        List<String> appPackages,
        int queueCapacity,
        int batchSize,
        Duration flushInterval,
        Duration connectTimeout,
        Duration requestTimeout) {

    public static final int DEFAULT_QUEUE_CAPACITY = 10_000;
    public static final int DEFAULT_BATCH_SIZE = 500;
    public static final Duration DEFAULT_FLUSH_INTERVAL = Duration.ofSeconds(5);
    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(5);

    public CollectorConfig {
        Objects.requireNonNull(collectorUrl, "collectorUrl");
        if (!"http".equalsIgnoreCase(collectorUrl.getScheme()) && !"https".equalsIgnoreCase(collectorUrl.getScheme())) {
            throw new IllegalArgumentException("collectorUrl must be an http or https URL");
        }
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("token must be set");
        }
        if (appName == null || appName.isBlank()) {
            appName = "application";
        }
        appPackages = appPackages == null ? List.of() : List.copyOf(appPackages);
        if (queueCapacity < 1 || batchSize < 1) {
            throw new IllegalArgumentException("queueCapacity and batchSize must be positive");
        }
        requirePositive(flushInterval, "flushInterval");
        requirePositive(connectTimeout, "connectTimeout");
        requirePositive(requestTimeout, "requestTimeout");
    }

    /** Settings with default queue, batch and timeout values. */
    public static CollectorConfig of(URI collectorUrl, String token, String appName, List<String> appPackages) {
        return new CollectorConfig(collectorUrl, token, appName, appPackages, DEFAULT_QUEUE_CAPACITY,
                DEFAULT_BATCH_SIZE, DEFAULT_FLUSH_INTERVAL, DEFAULT_CONNECT_TIMEOUT, DEFAULT_REQUEST_TIMEOUT);
    }

    /** The token is a secret and is left out. */
    @Override
    public String toString() {
        return "CollectorConfig[collectorUrl=" + collectorUrl + ", appName=" + appName + ", appPackages="
                + appPackages + ", queueCapacity=" + queueCapacity + ", batchSize=" + batchSize + ", flushInterval="
                + flushInterval + ", connectTimeout=" + connectTimeout + ", requestTimeout=" + requestTimeout + "]";
    }

    private static void requirePositive(Duration d, String name) {
        if (d == null || d.isZero() || d.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
