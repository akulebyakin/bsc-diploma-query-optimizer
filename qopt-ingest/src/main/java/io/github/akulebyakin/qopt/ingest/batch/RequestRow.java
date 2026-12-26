package io.github.akulebyakin.qopt.ingest.batch;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.StatementEvent;

/**
 * A row of {@code request_event} (V34, ADR 0076) without its project and source.
 *
 * @param durationNanos time of the whole request; null when the collector does not measure it
 */
record RequestRow(String requestId, String endpoint, long startedAtEpochMillis, Long durationNanos,
        long databaseNanos, int statements) {

    /**
     * The requests of a batch, one per request id: as reported, or, for a collector before ADR 0076, summed up from
     * the statements (without a total time).
     */
    static Collection<RequestRow> of(EventBatch batch) {
        Map<String, RequestRow> rows = new LinkedHashMap<>();
        List<RequestEvent> requests = batch.requests();
        if (requests != null) {
            for (RequestEvent r : requests) {
                rows.putIfAbsent(r.requestId(), new RequestRow(r.requestId(), r.endpoint(), r.startedAtEpochMillis(),
                        r.durationNanos(), r.databaseNanos(), r.statements()));
            }
            return rows.values();
        }
        for (StatementEvent s : batch.statements()) {
            if (s.requestId() != null && s.endpoint() != null) {
                rows.merge(s.requestId(), new RequestRow(s.requestId(), s.endpoint(), s.startedAtEpochMillis(), null,
                        s.durationNanos(), 1), RequestRow::plus);
            }
        }
        return rows.values();
    }

    /** The endpoint of the later statement counts: the first ones may run before the route is matched. */
    private RequestRow plus(RequestRow later) {
        return new RequestRow(requestId, later.endpoint, Math.min(startedAtEpochMillis, later.startedAtEpochMillis),
                null, databaseNanos + later.databaseNanos, statements + later.statements);
    }
}
