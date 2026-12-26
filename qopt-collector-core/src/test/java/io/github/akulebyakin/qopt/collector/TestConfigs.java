package io.github.akulebyakin.qopt.collector;

import java.net.URI;
import java.time.Duration;
import java.util.List;

final class TestConfigs {

    static final String APP_PACKAGE = "io.github.akulebyakin.qopt.sample";

    private TestConfigs() {
    }

    static CollectorConfig config(String url, int queueCapacity, int batchSize, Duration flush, Duration timeout) {
        return new CollectorConfig(URI.create(url), "test-token", "sample-app", List.of(APP_PACKAGE), queueCapacity,
                batchSize, flush, timeout, timeout, CollectorConfig.DEFAULT_HEARTBEAT_INTERVAL, null, 1, true);
    }

    static CollectorConfig withHeartbeat(String url, Duration heartbeat) {
        return new CollectorConfig(URI.create(url), "test-token", "sample-app", List.of(APP_PACKAGE), 100, 10,
                Duration.ofMillis(50), Duration.ofSeconds(1), Duration.ofSeconds(1), heartbeat, null, 1, true);
    }

    static CollectorConfig config(int queueCapacity, int batchSize, Duration flush) {
        return config("http://127.0.0.1:9", queueCapacity, batchSize, flush, Duration.ofSeconds(1));
    }

    static CollectorConfig withBackgroundRate(double rate) {
        return new CollectorConfig(URI.create("http://127.0.0.1:9"), "test-token", "sample-app",
                List.of(APP_PACKAGE), 100, 10, Duration.ofSeconds(30), Duration.ofSeconds(1), Duration.ofSeconds(1),
                CollectorConfig.DEFAULT_HEARTBEAT_INTERVAL, null, rate, true);
    }

    static CollectorConfig withoutRows() {
        return new CollectorConfig(URI.create("http://127.0.0.1:9"), "test-token", "sample-app",
                List.of(APP_PACKAGE), 100, 10, Duration.ofSeconds(30), Duration.ofSeconds(1), Duration.ofSeconds(1),
                CollectorConfig.DEFAULT_HEARTBEAT_INTERVAL, null, 1, false);
    }
}
