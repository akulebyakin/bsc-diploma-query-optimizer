package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.Fingerprints;
import io.github.akulebyakin.qopt.worker.analysis.PlanParser;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;

/**
 * C07 {@code PAGE_COUNT_SCAN} ({@code docs/checks/README.md}): a {@code select count(...)} whose generic plan reads a
 * large table sequentially, in an endpoint that also runs a paged SELECT ({@code LIMIT}, {@code OFFSET},
 * {@code FETCH FIRST}) on the same table. This is the count query that Spring Data runs for every {@code Page}. The
 * full-scan check (C02) may report the same statement with an index suggestion; this finding is about whether the
 * count is needed at all, so both are kept.
 */
public final class PageCountScanCheck implements PlanCheck {

    public static final String TYPE = "PAGE_COUNT_SCAN";

    private final long rowThreshold;

    public PageCountScanCheck(long rowThreshold) {
        this.rowThreshold = rowThreshold;
    }

    @Override
    public List<CheckFinding> check(List<FingerprintGroup> groups, String planJson, AnalysisDatabase.Session session,
                                    Map<String, List<FingerprintGroup>> byEndpoint, Map<String, Long> endpointTotals) {
        String sql = groups.get(0).sql();
        if (!SqlShapes.count(sql)) {
            return List.of();
        }
        List<CheckFinding> findings = new ArrayList<>();
        for (PlanParser.SeqScan scan : PlanParser.seqScans(planJson)) {
            Optional<AnalysisDatabase.Table> table = session.table(scan.schema(), scan.relation());
            if (table.isEmpty() || table.get().estimatedRows() <= rowThreshold) {
                continue;
            }
            AnalysisDatabase.Table t = table.get();
            for (FingerprintGroup g : groups) {
                if (findings.stream().anyMatch(f -> Objects.equals(f.endpoint(), g.endpoint()))) {
                    continue;
                }
                Optional<FingerprintGroup> paged = byEndpoint.getOrDefault(g.endpoint(), List.of()).stream()
                        .filter(o -> !o.fingerprint().equals(g.fingerprint()) && Fingerprints.isQuery(o.sql())
                                && SqlShapes.paged(o.sql()) && SqlShapes.mentionsTable(o.sql(), t.name()))
                        .findFirst();
                if (paged.isEmpty()) {
                    continue;
                }
                findings.add(new CheckFinding(TYPE, g.endpoint(), g.fingerprint(), g.sql(), g.calls(),
                        g.durationNanos(), Stats.share(g.durationNanos(), endpointTotals.get(g.endpoint())),
                        g.location(), null, List.of(
                        Fact.of("table", "Counted table", t.schema() + "." + t.name()),
                        Fact.of("table_rows", "Rows in the table (estimate)",
                                String.format(Locale.ROOT, "%,d", Math.round(t.estimatedRows()))),
                        Fact.of("scan_filter", "Filter of the scan", scan.filter() == null ? "none" : scan.filter()),
                        Fact.of("paged_statement", "Paged statement of the same endpoint",
                                SqlShapes.shorten(paged.get().sql(), 160)),
                        Fact.of("advice", "Fix", "Every page view counts all matching rows to show the number of"
                                + " pages. Return a Slice instead of a Page (no count query) and show \"next\""
                                + " instead of the page count, or use keyset pagination; if the filter is selective,"
                                + " an index helps the count too."),
                        Fact.of("no_suggestion_reason", "Why no verified suggestion",
                                "Removing the count is a change of the interface (no total number of pages); the"
                                        + " platform reports it and does not decide it."))));
            }
        }
        return findings;
    }
}
