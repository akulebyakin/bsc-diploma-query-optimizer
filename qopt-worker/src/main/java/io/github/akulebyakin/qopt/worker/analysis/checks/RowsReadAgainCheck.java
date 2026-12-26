package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.akulebyakin.qopt.worker.analysis.Fingerprints;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/**
 * C20 {@code ROWS_READ_AGAIN} ({@code docs/checks/README.md}): run after run, a job or an activity reads many rows,
 * nearly all of them the same as in its previous run, and writes nothing. The collector compares the rows itself
 * (ADR 0087) and sends the number only for these two kinds of work.
 */
public final class RowsReadAgainCheck implements RequestCheck {

    public static final String TYPE = "ROWS_READ_AGAIN";
    static final double MIN_REPEATED_SHARE = 0.9;
    static final int MIN_RUNS = 3;
    /** Lock table of ShedLock: a job that takes its lock has not written a result. */
    private static final String LOCK_TABLE = "shedlock";

    private final long minRows;
    private final Map<Accumulator.Key, Reads> found = new LinkedHashMap<>();

    public RowsReadAgainCheck(long minRows) {
        this.minRows = minRows;
    }

    private static final class Reads {
        private final Accumulator statements;
        private final List<Integer> rows = new ArrayList<>();
        private long rowsRead;
        private long rowsRepeated;
        private int comparedRuns;

        Reads(String sql) {
            statements = new Accumulator(sql);
        }
    }

    @Override
    public void acceptRequest(List<StatementRow> run) {
        boolean writes = run.stream().anyMatch(row -> !readsOnly(row.sql()));
        for (Map.Entry<String, List<StatementRow>> e : Accumulator.byFingerprint(run).entrySet()) {
            List<StatementRow> compared = e.getValue().stream().filter(row -> row.rowsRepeated() != null).toList();
            if (compared.isEmpty()) {
                continue;
            }
            StatementRow first = compared.get(0);
            Reads reads = found.computeIfAbsent(new Accumulator.Key(first.endpoint(), e.getKey()),
                    key -> new Reads(first.sql()));
            reads.comparedRuns++;
            long read = compared.stream().mapToLong(StatementRow::rowsRead).sum();
            long repeated = compared.stream().mapToLong(StatementRow::rowsRepeated).sum();
            if (writes || read < minRows || repeated < MIN_REPEATED_SHARE * read) {
                continue;
            }
            reads.statements.add(e.getValue());
            reads.rows.add((int) Math.min(Integer.MAX_VALUE, read));
            reads.rowsRead += read;
            reads.rowsRepeated += repeated;
        }
    }

    private static boolean readsOnly(String sql) {
        return Fingerprints.isQuery(sql) || SqlShapes.writtenTable(sql)
                .filter(table -> SqlShapes.bareName(table).equalsIgnoreCase(LOCK_TABLE)).isPresent();
    }

    @Override
    public List<CheckFinding> findings(Map<String, Long> endpointTotals) {
        List<CheckFinding> findings = new ArrayList<>();
        found.forEach((key, reads) -> {
            int runs = reads.rows.size();
            // most runs, not a few quiet ones of a job that otherwise has work to do
            if (runs < MIN_RUNS || runs * 2 < reads.comparedRuns) {
                return;
            }
            Accumulator statements = reads.statements;
            findings.add(new CheckFinding(TYPE, key.endpoint(), key.fingerprint(), statements.sql,
                    statements.executions, statements.durationNanos,
                    Stats.share(statements.durationNanos, endpointTotals.get(key.endpoint())), statements.location(),
                    null, List.of(
                            Fact.of("rows_median", "Rows read in one run (median)",
                                    String.format(Locale.ROOT, "%,d", Math.round(Stats.median(reads.rows)))),
                            Fact.of("repeated_share", "Read by the previous run as well",
                                    Math.round(100.0 * reads.rowsRepeated / reads.rowsRead) + " %"),
                            Fact.of("affected_requests", "Runs that read them again and wrote nothing", runs),
                            Fact.of("requests", "Runs compared", reads.comparedRuns),
                            Fact.of("table", "Table", SqlShapes.firstTable(statements.sql).orElse("?")),
                            Fact.of("advice", "Fix", "If these rows cannot be processed, exclude them or postpone them"
                                    + " (a status, or the time of the next attempt, in the WHERE clause). If they are"
                                    + " reference data, keep them in a cache."),
                            Fact.of("no_suggestion_reason", "Why no verified suggestion",
                                    "The fix changes which rows the job asks for; that decision is in the application"
                                            + " code."))));
        });
        return findings;
    }
}
