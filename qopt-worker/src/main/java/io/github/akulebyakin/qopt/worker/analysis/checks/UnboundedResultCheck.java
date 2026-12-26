package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.Fingerprints;
import io.github.akulebyakin.qopt.worker.analysis.PlanParser;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;

/**
 * C08 {@code UNBOUNDED_RESULT} ({@code docs/checks/README.md}): a SELECT without {@code LIMIT}, {@code OFFSET} or
 * {@code FETCH} with at least {@code minRows} result rows: the most rows that one execution read, where the collector
 * counted them (ADR 0086), else the estimate of the generic plan, which does not know the parameter values and says
 * nothing when the filter depends on a constant ({@link SqlShapes#constantCondition}, ADR 0085). It also catches a
 * collection fetch that Hibernate paginates in memory (the SQL then has no {@code LIMIT}, HHH000104/HHH90003004).
 */
public final class UnboundedResultCheck implements PlanCheck {

    public static final String TYPE = "UNBOUNDED_RESULT";

    private final long minRows;

    public UnboundedResultCheck(long minRows) {
        if (minRows < 1) {
            throw new IllegalArgumentException("minRows must be at least 1");
        }
        this.minRows = minRows;
    }

    @Override
    public List<CheckFinding> check(List<FingerprintGroup> groups, String planJson, AnalysisDatabase.Session session,
                                    Map<String, List<FingerprintGroup>> byEndpoint, Map<String, Long> endpointTotals) {
        String sql = groups.get(0).sql();
        if (!Fingerprints.isQuery(sql) || SqlShapes.paged(sql) || SqlShapes.count(sql)) {
            return List.of();
        }
        double estimate = SqlShapes.constantCondition(sql) ? 0 : PlanParser.rootRows(planJson);
        List<CheckFinding> findings = new ArrayList<>();
        for (FingerprintGroup g : groups) {
            boolean counted = g.maxRowsRead() != null;
            double rows = counted ? g.maxRowsRead().doubleValue() : estimate;
            if (rows < minRows) {
                continue;
            }
            findings.add(new CheckFinding(TYPE, g.endpoint(), g.fingerprint(), g.sql(), g.calls(), g.durationNanos(),
                    Stats.share(g.durationNanos(), endpointTotals.get(g.endpoint())), g.location(), null, List.of(
                    Fact.of(counted ? "rows_read" : "estimated_rows",
                            counted ? "Rows read (most in one execution)" : "Result rows (planner estimate)",
                            String.format(Locale.ROOT, "%,d", Math.round(rows))),
                    Fact.of("threshold", "Threshold", String.format(Locale.ROOT, "%,d", minRows)),
                    Fact.of("first_table", "First table", SqlShapes.firstTable(g.sql()).orElse("?")),
                    Fact.of("advice", "Fix", "Page the result (Pageable, LIMIT) or read fewer columns (a DTO"
                            + " projection). If Hibernate logs HHH000104 or HHH90003004, a collection is fetched with"
                            + " pagination and paged in memory: page the ids first, then fetch the collection for"
                            + " those ids."),
                    Fact.of("no_suggestion_reason", "Why no verified suggestion",
                            "A paged or projected variant changes what the application reads; its SQL is not built"
                                    + " by the platform yet (batch 2, query rewrite)."))));
        }
        return findings;
    }
}
