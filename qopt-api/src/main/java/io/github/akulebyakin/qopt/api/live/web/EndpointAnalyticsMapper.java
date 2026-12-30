package io.github.akulebyakin.qopt.api.live.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import io.github.akulebyakin.qopt.api.live.service.EndpointAnalytics;
import io.github.akulebyakin.qopt.api.live.service.EndpointAnalytics.Spread;
import io.github.akulebyakin.qopt.api.live.service.EndpointAnalytics.Times;
import io.github.akulebyakin.qopt.api.live.web.dto.EndpointAnalyticsResponse;

/** {@link EndpointAnalytics} to the schema {@code EndpointAnalytics}. */
final class EndpointAnalyticsMapper {

    private EndpointAnalyticsMapper() {
    }

    static EndpointAnalyticsResponse toDto(EndpointAnalytics a) {
        Times total = a.total();
        return new EndpointAnalyticsResponse(utc(a.from()), utc(a.to()), utc(a.firstRequestAt()), total.requests(),
                total.measured(), millis(total.responseNs()), millis(total.databaseNs()), a.stepSeconds(),
                a.series().stream().map(s -> new EndpointAnalyticsResponse.Point(utc(s.at()), s.times().requests(),
                        millis(s.times().responseNs()), millis(s.p95Ns()), millis(s.times().databaseNs()))).toList(),
                a.endpoints().stream().map(EndpointAnalyticsMapper::endpoint).toList());
    }

    private static EndpointAnalyticsResponse.Endpoint endpoint(EndpointAnalytics.Endpoint e) {
        Times times = e.times();
        Spread spread = e.spread();
        return new EndpointAnalyticsResponse.Endpoint(e.name(), e.kind(), utc(e.lastRequestAt()), times.requests(), times.measured(),
                e.failed(), millis(times.responseNs()), spread == null ? null : millis(spread.p95Ns()),
                spread == null ? null : millis((double) spread.minNs()),
                spread == null ? null : millis((double) spread.maxNs()), millis(times.databaseNs()),
                millis((double) e.databaseNs()), Math.round(times.queriesPerRequest() * 10) / 10.0, e.isNew(),
                e.growth() == null ? null : Math.round(e.growth() * 10) / 10.0,
                e.problems().stream().map(p -> new EndpointAnalyticsResponse.Problem(p.id(), p.type(), p.title()))
                        .toList(),
                e.suggestions().stream().map(s -> new EndpointAnalyticsResponse.Suggestion(s.id(), s.problemId(),
                        s.title(), s.verdict(), s.speedup(), s.lastVerificationId())).toList());
    }

    /** Nanoseconds to milliseconds with three decimals (one microsecond); null stays null. */
    private static Double millis(Double nanos) {
        return nanos == null ? null : Math.round(nanos / 1_000.0) / 1_000.0;
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
