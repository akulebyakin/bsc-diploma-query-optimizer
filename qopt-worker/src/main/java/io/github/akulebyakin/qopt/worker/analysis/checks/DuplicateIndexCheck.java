package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.IndexEntry;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;

/**
 * C09 {@code DUPLICATE_INDEX} ({@code docs/checks/README.md}): two or more valid indexes of one table with the same
 * signature. One is kept (primary key, then an index of a constraint, then a unique index, then the oldest); each
 * other one is a finding, unless it backs a constraint, which a plain {@code DROP INDEX} cannot remove. A finding is
 * attached to the most expensive observed write of the table, else to the most expensive statement that names it; a
 * table no observed statement names gives no finding. It has no endpoint and is identified by the index.
 */
public final class DuplicateIndexCheck implements CatalogCheck {

    public static final String TYPE = "DUPLICATE_INDEX";

    private static final Comparator<IndexEntry> KEEP_FIRST = Comparator
            .comparing((IndexEntry i) -> !i.primary())
            .thenComparing(i -> !i.constraint())
            .thenComparing(i -> !i.unique());

    @Override
    public List<CheckFinding> check(AnalysisDatabase.Session session, List<FingerprintGroup> groups) {
        Map<List<String>, List<IndexEntry>> same = new LinkedHashMap<>();
        Set<String> tables = new HashSet<>();
        for (IndexEntry entry : session.indexCatalog()) {
            tables.add(entry.table());
            same.computeIfAbsent(List.of(entry.schema(), entry.table(), entry.signature()), k -> new ArrayList<>())
                    .add(entry);
        }
        List<CheckFinding> findings = new ArrayList<>();
        for (List<IndexEntry> indexes : same.values()) {
            if (indexes.size() < 2) {
                continue;
            }
            List<IndexEntry> ranked = new ArrayList<>(indexes);
            ranked.sort(KEEP_FIRST); // stable: the catalog order (oid) decides among equals
            IndexEntry kept = ranked.get(0);
            Optional<FingerprintGroup> anchor = anchor(groups, kept.table());
            if (anchor.isEmpty()) {
                continue;
            }
            for (IndexEntry duplicate : ranked.subList(1, ranked.size())) {
                if (duplicate.constraint()) {
                    continue;
                }
                FingerprintGroup g = anchor.get();
                String qualified = duplicate.schema() + "." + duplicate.name();
                List<Fact> facts = new ArrayList<>(List.of(
                        Fact.of("table", "Table", kept.schema() + "." + kept.table()),
                        Fact.of("duplicate_index", "Duplicate index", qualified),
                        Fact.of("kept_index", "Same as", kept.schema() + "." + kept.name()),
                        Fact.of("definition", "Definition of the duplicate", duplicate.definition()),
                        Fact.of("copies", "Indexes with this definition", indexes.size())));
                String other = tableNamedBy(duplicate, tables);
                if (other != null) {
                    facts.add(Fact.of("named_after", "Named after another table", other));
                }
                facts.addAll(List.of(
                        Fact.of("advice", "Fix", "DROP INDEX " + qualified + "; then find what creates it (for"
                                + " example a schema script without index names that runs on every start,"
                                + " spring.sql.init.mode=always) so it does not come back."
                                + (other == null ? "" : " Its name starts with \"" + other + "\", so it was probably"
                                        + " meant for that table: check whether " + other + " lacks this index.")),
                        Fact.of("no_suggestion_reason", "Why no verified suggestion",
                                "A duplicate index costs time on every write and disk space; the replay measures"
                                        + " reads only, so it can show that reads do not get slower, not the gain.")));
                findings.add(new CheckFinding(TYPE, null, g.fingerprint(), g.sql(), g.calls(), g.durationNanos(), null,
                        g.location(), qualified, facts));
            }
        }
        return findings;
    }

    /**
     * The table of the catalog whose name the index name starts with (after an {@code idx_}-like prefix), when that is
     * not the table of the index; null otherwise. The longest match decides, so {@code order_items_id_idx} names
     * {@code order_items} and not {@code order}.
     */
    static String tableNamedBy(IndexEntry index, Set<String> tables) {
        String name = index.name().toLowerCase(Locale.ROOT).replaceFirst("^(idx|ix|index|uk|uq)_", "");
        return tables.stream()
                .filter(t -> name.startsWith(t.toLowerCase(Locale.ROOT) + "_"))
                .max(Comparator.comparingInt(String::length))
                .filter(t -> !t.equals(index.table()))
                .orElse(null);
    }

    /** Most expensive write of the table, else most expensive statement that names it. */
    static Optional<FingerprintGroup> anchor(List<FingerprintGroup> groups, String table) {
        Comparator<FingerprintGroup> byTime = Comparator.comparingLong(FingerprintGroup::durationNanos);
        Optional<FingerprintGroup> write = groups.stream()
                .filter(g -> SqlShapes.writtenTable(g.sql()).map(SqlShapes::bareName).filter(table::equals).isPresent())
                .max(byTime);
        return write.isPresent() ? write
                : groups.stream().filter(g -> SqlShapes.mentionsTable(g.sql(), table)).max(byTime);
    }
}
