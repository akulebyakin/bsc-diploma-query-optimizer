package io.github.akulebyakin.qopt.api.version.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import io.github.akulebyakin.qopt.api.version.service.ApplicationVersion;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Figures;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Ratio;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Side;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Work;
import io.github.akulebyakin.qopt.api.version.service.VersionComparisonService;
import io.github.akulebyakin.qopt.api.version.web.dto.VersionComparisonResponse;
import io.github.akulebyakin.qopt.api.version.web.dto.VersionList;

/** Service records to the schemas {@code VersionList} and {@code VersionComparison}. */
final class VersionMapper {

    private VersionMapper() {
    }

    static VersionList toDto(List<ApplicationVersion> versions) {
        return new VersionList(versions.stream().map(v -> new VersionList.Item(v.version(), v.source(), v.runs(),
                utc(v.firstRunAt()), utc(v.lastRunAt()))).toList());
    }

    static VersionComparisonResponse toDto(VersionComparison c) {
        return new VersionComparisonResponse(c.evidence().name(), side(c.before()), side(c.after()),
                VersionComparisonService.MINIMUM_RUNS, c.works().stream().map(VersionMapper::work).toList());
    }

    private static VersionComparisonResponse.Side side(Side s) {
        return new VersionComparisonResponse.Side(s.version(), s.runs(), utc(s.firstRunAt()), utc(s.lastRunAt()));
    }

    private static VersionComparisonResponse.Work work(Work w) {
        return new VersionComparisonResponse.Work(w.name(), figures(w.before()), figures(w.after()),
                w.statements() == null ? null : w.statements().name(), ratio(w.database()), ratio(w.response()),
                w.verdict());
    }

    private static VersionComparisonResponse.Figures figures(Figures f) {
        return f == null ? null : new VersionComparisonResponse.Figures(f.runs(),
                Math.round(f.statementsPerRun() * 10) / 10.0, millis(f.databaseNs()),
                f.responseNs() == null ? null : millis(f.responseNs()));
    }

    private static VersionComparisonResponse.Ratio ratio(Ratio r) {
        return r == null ? null : new VersionComparisonResponse.Ratio(rounded(r.ratio()), rounded(r.ciLower()),
                rounded(r.ciUpper()), r.verdict());
    }

    /** Four decimals. */
    private static double rounded(double ratio) {
        return Math.round(ratio * 10_000) / 10_000.0;
    }

    private static double millis(double nanos) {
        return Math.round(nanos / 1_000.0) / 1_000.0;
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
