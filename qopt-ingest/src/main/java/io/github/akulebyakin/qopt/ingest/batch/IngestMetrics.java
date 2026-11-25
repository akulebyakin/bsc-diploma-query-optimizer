package io.github.akulebyakin.qopt.ingest.batch;

import io.github.akulebyakin.qopt.commons.events.Topics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.stereotype.Component;

/**
 * Custom meters of the ingest service (ADR 0023, docs/backend/observability.md section 2.1). Prometheus names:
 * {@code qopt_ingest_batches_total{result}}, {@code qopt_ingest_statements_total} and
 * {@code qopt_events_publish_failures_total{topic}}. Every result tag is registered at start-up, so the series exist
 * with value 0 before the first request.
 */
@Component
public class IngestMetrics {

    static final String BATCHES = "qopt.ingest.batches";
    static final String STATEMENTS = "qopt.ingest.statements";
    static final String PUBLISH_FAILURES = "qopt.events.publish.failures";

    /** Values of the {@code result} tag of {@code qopt_ingest_batches_total}. */
    public enum Result {
        /** stored, answered 202 */
        ACCEPTED,
        /** malformed or over a limit, answered 400 */
        REJECTED,
        /** missing or unknown project key, answered 401 */
        UNAUTHORIZED,
        /** database error, answered 500 */
        FAILED;

        String tag() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private final MeterRegistry registry;
    private final Counter statements;

    IngestMetrics(MeterRegistry registry) {
        this.registry = registry;
        for (Result result : Result.values()) {
            batches(result);
        }
        this.statements = Counter.builder(STATEMENTS)
                .description("Statements stored from accepted collector batches")
                .register(registry);
        publishFailures(Topics.INGEST_BATCH_RECEIVED);
    }

    /** A batch with {@code statementCount} statements was stored. */
    public void accepted(int statementCount) {
        batches(Result.ACCEPTED).increment();
        statements.increment(statementCount);
    }

    /** A batch was refused or failed with the given result. */
    public void refused(Result result) {
        batches(result).increment();
    }

    void publishFailed(String topic) {
        publishFailures(topic).increment();
    }

    private Counter batches(Result result) {
        return Counter.builder(BATCHES)
                .description("Collector batches by result")
                .tag("result", result.tag())
                .register(registry);
    }

    private Counter publishFailures(String topic) {
        return Counter.builder(PUBLISH_FAILURES)
                .description("Events that could not be published to Kafka")
                .tag("topic", topic)
                .register(registry);
    }
}
