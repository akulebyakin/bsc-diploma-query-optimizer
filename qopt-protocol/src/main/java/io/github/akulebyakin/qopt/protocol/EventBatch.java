package io.github.akulebyakin.qopt.protocol;

import java.util.List;
import java.util.Objects;

/**
 * One batch of collected statements and requests sent by the collector.
 *
 * @param protocolVersion {@link Protocol#VERSION} of the sender
 * @param appName         name of the target application ({@code spring.application.name} or configured)
 * @param collectorVersion version of the collector that produced the batch
 * @param sentAtEpochMillis time the batch was sent, epoch milliseconds
 * @param droppedEvents   events dropped since the previous batch: queue overflow or failed send; requests not sampled
 *                        are not counted
 * @param statements      collected statements, in execution order within each request
 * @param source          what the application was running for; {@link TrafficSource#APPLICATION} if the sender does
 *                        not say (collector before ADR 0076)
 * @param requests        finished requests; null if the sender does not measure them (collector before ADR 0076)
 * @param appVersion      version of the target application, by which two versions are compared (ADR 0090); null if unknown
 * @param queues          unread messages of the Kafka topics; null in most batches, because they are read only every
 *                        10 seconds and only if the application reports outcomes (ADR 0113)
 */
public record EventBatch(
        int protocolVersion,
        String appName,
        String collectorVersion,
        long sentAtEpochMillis,
        long droppedEvents,
        List<StatementEvent> statements,
        TrafficSource source,
        List<RequestEvent> requests,
        String appVersion,
        List<QueueLag> queues) {

    public EventBatch {
        Objects.requireNonNull(appName, "appName");
        Objects.requireNonNull(collectorVersion, "collectorVersion");
        if (droppedEvents < 0) {
            throw new IllegalArgumentException("droppedEvents must not be negative");
        }
        statements = List.copyOf(statements);
        source = source == null ? TrafficSource.APPLICATION : source;
        requests = requests == null ? null : List.copyOf(requests);
        queues = queues == null ? null : List.copyOf(queues);
    }

    /** False for a heartbeat: neither statements nor requests. */
    public boolean hasData() {
        return !statements.isEmpty() || (requests != null && !requests.isEmpty());
    }

    /** A batch that says nothing about Kafka topics. */
    public EventBatch(int protocolVersion, String appName, String collectorVersion, long sentAtEpochMillis,
                      long droppedEvents, List<StatementEvent> statements, TrafficSource source,
                      List<RequestEvent> requests, String appVersion) {
        this(protocolVersion, appName, collectorVersion, sentAtEpochMillis, droppedEvents, statements, source, requests,
                appVersion, null);
    }

    /** A batch of an application whose version is unknown. */
    public EventBatch(int protocolVersion, String appName, String collectorVersion, long sentAtEpochMillis,
                      long droppedEvents, List<StatementEvent> statements, TrafficSource source,
                      List<RequestEvent> requests) {
        this(protocolVersion, appName, collectorVersion, sentAtEpochMillis, droppedEvents, statements, source, requests,
                null);
    }

    /** A batch of a collector that does not measure requests. */
    public EventBatch(int protocolVersion, String appName, String collectorVersion, long sentAtEpochMillis,
                      long droppedEvents, List<StatementEvent> statements) {
        this(protocolVersion, appName, collectorVersion, sentAtEpochMillis, droppedEvents, statements, null, null, null);
    }
}
