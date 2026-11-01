package io.github.akulebyakin.qopt.protocol;

import java.util.List;
import java.util.Objects;

/**
 * One batch of collected statements sent by the collector.
 *
 * @param protocolVersion {@link Protocol#VERSION} of the sender
 * @param appName         name of the target application ({@code spring.application.name} or configured)
 * @param collectorVersion version of the collector that produced the batch
 * @param sentAtEpochMillis time the batch was sent, epoch milliseconds
 * @param droppedEvents   events dropped since the previous batch: queue overflow or failed send; requests not sampled
 *                        are not counted
 * @param statements      collected statements, in execution order within each request
 */
public record EventBatch(
        int protocolVersion,
        String appName,
        String collectorVersion,
        long sentAtEpochMillis,
        long droppedEvents,
        List<StatementEvent> statements) {

    public EventBatch {
        Objects.requireNonNull(appName, "appName");
        Objects.requireNonNull(collectorVersion, "collectorVersion");
        if (droppedEvents < 0) {
            throw new IllegalArgumentException("droppedEvents must not be negative");
        }
        statements = List.copyOf(statements);
    }
}
