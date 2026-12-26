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
                batchSize, flush, timeout, timeout, CollectorConfig.DEFAULT_HEARTBEAT_INTERVAL, null);
    }

    static CollectorConfig withHeartbeat(String url, Duration heartbeat) {
        return new CollectorConfig(URI.create(url), "test-token", "sample-app", List.of(APP_PACKAGE), 100, 10,
                Duration.ofMillis(50), Duration.ofSeconds(1), Duration.ofSeconds(1), heartbeat, null);
    }

    static CollectorConfig config(int queueCapacity, int batchSize, Duration flush) {
        return config("http://127.0.0.1:9", queueCapacity, batchSize, flush, Duration.ofSeconds(1));
    }
}
