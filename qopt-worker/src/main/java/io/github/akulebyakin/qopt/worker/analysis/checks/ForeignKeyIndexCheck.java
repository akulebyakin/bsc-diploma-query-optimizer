package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.ForeignKey;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.IndexAdvisor;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;

/**
 * C21 {@code FK_WITHOUT_INDEX} ({@code docs/checks/README.md}, ADR 0098): a foreign key whose columns no usable index
 * starts with. It reads the schema only, so it also works on a copy without rows, where a full scan is never slow. A
 * key is reported only if the application needs the index: a statement looks up rows by the columns, or deletes rows of
 * the referenced table, for which PostgreSQL looks up the rows that point to them. The most expensive of these
 * statements carries the finding, which has no endpoint and is identified by the key.
 */
public final class ForeignKeyIndexCheck implements CatalogCheck {

    public static final String TYPE = "FK_WITHOUT_INDEX";

    @Override
    public List<CheckFinding> check(AnalysisDatabase.Session session, List<FingerprintGroup> groups) {
        List<CheckFinding> findings = new ArrayList<>();
        for (ForeignKey key : session.foreignKeysWithoutIndex()) {
            List<FingerprintGroup> reads = groups.stream().filter(g -> looksUp(g.sql(), key)).toList();
            List<FingerprintGroup> deletes = groups.stream().filter(g -> deletes(g.sql(), key)).toList();
            Stream.concat(reads.stream(), deletes.stream())
                    .max(Comparator.comparingLong(FingerprintGroup::durationNanos))
                    .ifPresent(g -> findings.add(finding(key, g, reads, deletes)));
        }
        return findings;
    }

    private static boolean looksUp(String sql, ForeignKey key) {
        return key.columns().stream().allMatch(c -> SqlShapes.looksUpBy(sql, key.table().name(), c));
    }

    private static boolean deletes(String sql, ForeignKey key) {
        return SqlShapes.writeKind(sql).filter("DELETE"::equals).isPresent()
                && SqlShapes.writtenTable(sql).map(SqlShapes::bareName).filter(key.referencedTable()::equals).isPresent();
    }

    private static CheckFinding finding(ForeignKey key, FingerprintGroup g, List<FingerprintGroup> reads,
                                        List<FingerprintGroup> deletes) {
        String table = key.table().schema() + "." + key.table().name();
        String columns = String.join(", ", key.columns());
        String ddl = IndexAdvisor.ddl(key.table(),
                key.columns().stream().map(c -> new IndexAdvisor.IndexColumn(c, null)).toList());
        List<Fact> facts = new ArrayList<>(List.of(
                Fact.of("table", "Table", table),
                Fact.of("foreign_key", "Foreign key", key.table().name() + "." + columns),
                Fact.of("constraint", "Constraint", key.name()),
                Fact.of("references", "References", key.referencedTable()),
                Fact.of("filters", "Executions that look up rows by it", calls(reads)),
                Fact.of("parent_deletes", "Executions that delete from " + key.referencedTable(), calls(deletes))));
        if (key.table().estimatedRows() >= 0) {
            facts.add(Fact.of("table_rows", "Rows of the table in the copy", (long) key.table().estimatedRows()));
        }
        facts.addAll(List.of(
                Fact.of(DuplicateIndexCheck.MISSING_INDEX, "Missing index", ddl),
                Fact.of("advice", "Fix", ddl + "; PostgreSQL creates an index for a primary key, but not for a foreign"
                        + " key. Until then each of these executions reads the whole table."),
                Fact.of("no_suggestion_reason", "Why no verified suggestion",
                        "This check reads only the schema. A suggestion to verify comes with the full scan, once the"
                                + " table in the copy is large enough.")));
        return new CheckFinding(TYPE, null, g.fingerprint(), g.sql(), g.calls(), g.durationNanos(), null, g.location(),
                table + "(" + columns + ")", facts);
    }

    private static long calls(List<FingerprintGroup> groups) {
        return groups.stream().mapToLong(FingerprintGroup::calls).sum();
    }
}
