package io.github.akulebyakin.qopt.api.live.web;

import java.time.ZoneOffset;

import io.github.akulebyakin.qopt.api.live.service.RunQueries;
import io.github.akulebyakin.qopt.api.live.web.dto.RunQueriesResponse;

/** {@link RunQueries} to the schema {@code RunQueries}. */
final class RunQueriesMapper {

    private RunQueriesMapper() {
    }

    static RunQueriesResponse toDto(RunQueries r) {
        return new RunQueriesResponse(r.runs(),
                r.average().stream().map(q -> new RunQueriesResponse.Average(q.sql(), q.place(),
                        Math.round(q.shareOfRuns() * 1000) / 1000.0, tenths(q.executions()), millis(q.durationNs()),
                        q.rowsRead() == null ? null : tenths(q.rowsRead()))).toList(),
                r.omittedQueries(), r.recorded().stream().map(RunQueriesMapper::run).toList(),
                r.latest().stream().map(l -> new RunQueriesResponse.Latest(l.startedAt().atOffset(ZoneOffset.UTC),
                        l.durationNs() == null ? null : millis(l.durationNs()), millis(l.databaseNs()), l.queries()))
                        .toList());
    }

    private static RunQueriesResponse.Run run(RunQueries.RecordedRun r) {
        return new RunQueriesResponse.Run(r.choice(), r.startedAt().atOffset(ZoneOffset.UTC),
                r.durationNs() == null ? null : millis(r.durationNs()),
                r.queries().stream().map(q -> new RunQueriesResponse.Query(q.sql(), q.place(), q.executions(),
                        millis(q.durationNs()), q.rowsRead() == null ? null : tenths(q.rowsRead()),
                        q.bars().stream().map(b -> new RunQueriesResponse.Bar(millis(b.startNs()), millis(b.endNs())))
                                .toList())).toList(),
                r.omittedQueries());
    }

    private static double tenths(double value) {
        return Math.round(value * 10) / 10.0;
    }

    /** Nanoseconds to milliseconds with three decimals (one microsecond). */
    private static double millis(double nanos) {
        return Math.round(nanos / 1_000.0) / 1_000.0;
    }
}
