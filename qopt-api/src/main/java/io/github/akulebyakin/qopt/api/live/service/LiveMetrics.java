package io.github.akulebyakin.qopt.api.live.service;

import java.time.Duration;
import java.util.Locale;
import java.util.function.Supplier;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import org.springframework.stereotype.Component;

/**
 * Metrics of the live telemetry (Prometheus names):
 * <ul>
 *   <li>{@code qopt_live_events_total{result}}: {@code IngestBatchReceived} events handled by the live listener;</li>
 *   <li>{@code qopt_live_publish_delay_seconds}: from the time the ingest service stored a batch to the moment its
 *       snapshot was published to Redis (Kafka delivery and processing, without the collector flush and without
 *       the last hop to the browser);</li>
 *   <li>{@code qopt_live_streams}: streams open on this replica.</li>
 * </ul>
 */
@Component
public class LiveMetrics {

    /** Outcome of one handled event. */
    public enum Result { PUBLISHED, UNKNOWN_BATCH, FAILED }

    private final MeterRegistry registry;
    private final Timer publishDelay;

    public LiveMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.publishDelay = Timer.builder("qopt.live.publish.delay")
                .description("Stored batch to snapshot published for the live streams")
                .publishPercentileHistogram()
                .register(registry);
        for (Result result : Result.values()) {
            counter(result);
        }
    }

    void event(Result result) {
        counter(result).increment();
    }

    void publishDelay(Duration delay) {
        publishDelay.record(delay.isNegative() ? Duration.ZERO : delay);
    }

    /** Registers the gauge of open streams; {@code open} is read on every scrape. */
    public void streams(Supplier<Number> open) {
        Gauge.builder("qopt.live.streams", open).description("Live streams open on this replica")
                .register(registry);
    }

    private Counter counter(Result result) {
        return Counter.builder("qopt.live.events").description("Batch events handled by the live telemetry")
                .tag("result", result.name().toLowerCase(Locale.ROOT)).register(registry);
    }
}
