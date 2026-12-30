package io.github.akulebyakin.qopt.ingest.batch;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.RunOutcome;
import io.github.akulebyakin.qopt.protocol.StatementEvent;

/**
 * A row of {@code request_event} (V34, ADR 0076) without its project and source.
 *
 * @param durationNanos time of the whole request; null when the collector does not measure it
 * @param connection    use of a database connection; null if the collector reports none (ADR 0087)
 * @param outcome       how it ended; null if the collector does not say (ADR 0113)
 */
record RequestRow(String requestId, String endpoint, long startedAtEpochMillis, Long durationNanos,
        long databaseNanos, int statements, ConnectionUse connection, RunOutcome outcome) {

    /**
     * The requests and background runs of a batch, one per request id: as reported, or summed up from the statements
     * (without a total time) for a collector before ADR 0076 and for work of an unknown kind, whose end the collector
     * does not see (ADR 0086).
     */
    static Collection<RequestRow> of(EventBatch batch) {
        Map<String, RequestRow> rows = new LinkedHashMap<>();
        List<RequestEvent> requests = batch.requests();
        if (requests != null) {
            for (RequestEvent r : requests) {
                rows.putIfAbsent(r.requestId(), new RequestRow(r.requestId(), r.endpoint(), r.startedAtEpochMillis(),
                        r.durationNanos(), r.databaseNanos(), r.statements(), r.connection(), r.outcome()));
            }
        }
        for (StatementEvent s : batch.statements()) {
            if (s.requestId() != null && s.endpoint() != null
                    && (requests == null || EndpointKind.of(s.endpoint()) == EndpointKind.OTHER)) {
                rows.merge(s.requestId(), new RequestRow(s.requestId(), s.endpoint(), s.startedAtEpochMillis(), null,
                        s.durationNanos(), 1, null, null), RequestRow::plus);
            }
        }
        return rows.values();
    }

    /** The endpoint of the later statement counts: the first ones may run before the route is matched. */
    private RequestRow plus(RequestRow later) {
        return new RequestRow(requestId, later.endpoint, Math.min(startedAtEpochMillis, later.startedAtEpochMillis),
                null, databaseNanos + later.databaseNanos, statements + later.statements, null, null);
    }
}
