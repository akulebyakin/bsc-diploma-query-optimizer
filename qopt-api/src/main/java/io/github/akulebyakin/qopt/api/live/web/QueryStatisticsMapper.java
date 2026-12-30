package io.github.akulebyakin.qopt.api.live.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import io.github.akulebyakin.qopt.api.live.service.QueryStatistics;
import io.github.akulebyakin.qopt.api.live.web.dto.QueryStatisticsResponse;

/** {@link QueryStatistics} to the schema {@code QueryStatistics}. */
final class QueryStatisticsMapper {

    private QueryStatisticsMapper() {
    }

    static QueryStatisticsResponse toDto(QueryStatistics s) {
        return new QueryStatisticsResponse(utc(s.from()), utc(s.to()), figures(s.total()), s.stepSeconds(),
                points(s.series()),
                s.origins().stream().map(o -> new QueryStatisticsResponse.Origin(o.origin(), figures(o.figures()),
                        points(o.series()), o.endpoints().stream()
                                .map(e -> new QueryStatisticsResponse.Endpoint(e.name(), figures(e.figures())))
                                .toList())).toList(),
                s.queries().stream().map(QueryStatisticsMapper::query).toList(), s.omittedQueries(),
                latest(s.latest()),
                s.runs().stream().map(r -> new QueryStatisticsResponse.Runs(r.origin(), r.runs(), r.failed(), r.retried(),
                        r.meanWaitNs() == null ? null : millis(r.meanWaitNs()))).toList(),
                s.queues().stream().map(q -> new QueryStatisticsResponse.Queue(q.group(), q.topic(), q.messages(),
                        utc(q.reportedAt()))).toList());
    }

    private static QueryStatisticsResponse.Latest latest(QueryStatistics.Latest l) {
        return new QueryStatisticsResponse.Latest(utc(l.from()), utc(l.to()), l.executions(),
                l.queries().stream().map(q -> new QueryStatisticsResponse.LatestQuery(q.sql(), q.origin(),
                        q.endpoint())).toList(),
                l.shown().stream().map(e -> new QueryStatisticsResponse.Execution(e.id(), utc(e.at()),
                        millis(e.durationNs()), e.failed(), e.query())).toList());
    }

    private static QueryStatisticsResponse.Query query(QueryStatistics.Query q) {
        return new QueryStatisticsResponse.Query(q.id(), q.sql(), q.origin(), q.endpoint(), q.place(),
                figures(q.figures()), q.rowsRead() == null ? null : Math.round(q.rowsRead() * 10) / 10.0,
                q.problems().stream().map(p -> new QueryStatisticsResponse.Problem(p.id(), p.type())).toList());
    }

    private static List<QueryStatisticsResponse.Point> points(List<QueryStatistics.Step> steps) {
        return steps.stream().map(p -> new QueryStatisticsResponse.Point(utc(p.at()), p.executions(), p.failed(),
                millis(p.durationNs()))).toList();
    }

    private static QueryStatisticsResponse.Figures figures(QueryStatistics.Figures f) {
        boolean none = f.executions() == 0;
        return new QueryStatisticsResponse.Figures(f.executions(), f.failed(), millis(f.durationNs()),
                none ? null : millis((double) f.durationNs() / f.executions()), none ? null : millis(f.p95Ns()),
                none ? null : millis(f.maxNs()));
    }

    /** Nanoseconds to milliseconds with three decimals (one microsecond). */
    private static double millis(double nanos) {
        return Math.round(nanos / 1_000.0) / 1_000.0;
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
