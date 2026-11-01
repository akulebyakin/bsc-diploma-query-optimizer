package io.github.akulebyakin.qopt.platform.analysis;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Column;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Index;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Table;
import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Predicate;

/**
 * US3.1: derives a btree index from the predicates of a sequential scan's filter. Equality columns come first, then
 * the first range column (a btree can use only one range column for its index condition, so further range columns
 * are left out). A prefix {@code LIKE} (at least one observed value with a trailing and no leading {@code %}, see
 * {@link LikeShapes}) is a range column; under a collation other than {@code C} or {@code POSIX} a default btree
 * cannot serve it, so the column gets {@code text_pattern_ops}. Other {@code LIKE} patterns are not indexable by a
 * btree and are left out. A recommendation that an existing valid, non-partial btree index already covers is skipped.
 */
public final class IndexAdvisor {

    static final String PATTERN_OPS = "text_pattern_ops";
    private static final Set<String> PATTERN_OPCLASSES = Set.of("text_pattern_ops", "varchar_pattern_ops",
            "bpchar_pattern_ops");
    private static final Set<String> C_COLLATIONS = Set.of("C", "POSIX");
    private static final Pattern SIMPLE_IDENTIFIER = Pattern.compile("[a-z_][a-z0-9_$]*");

    /** One index column; {@code opclass} null for the default operator class. */
    public record IndexColumn(String name, String opclass) {
    }

    /** A proposed index: equality columns first; {@code ddl} is ready to run on the analysis copy. */
    public record IndexCandidate(List<IndexColumn> columns, int equalityColumns, String ddl) {
    }

    /** Result: a candidate, or the reason why there is none. */
    public record Advice(Optional<IndexCandidate> candidate, String reason) {

        static Advice none(String reason) {
            return new Advice(Optional.empty(), reason);
        }
    }

    /**
     * Per parameter index: how many executions bound a value with a trailing and no leading {@code %} ("prefix") out
     * of all executions with a value shape for that parameter. One prefix execution is enough for a candidate: the
     * index helps those executions, and whether it helps the whole workload is for verification to decide (US4.1).
     */
    public record LikeShapes(Map<Integer, long[]> prefixAndTotalByParam) {

        boolean prefix(int paramIndex) {
            long[] counts = prefixAndTotalByParam.get(paramIndex);
            return counts != null && counts[0] > 0;
        }
    }

    private IndexAdvisor() {
    }

    public static Advice advise(Table table, List<Predicate> predicates, Map<String, Column> columns,
                                LikeShapes shapes, List<Index> existing) {
        Set<String> equality = new LinkedHashSet<>();
        IndexColumn range = null;
        for (Predicate p : predicates) {
            Column column = columns.get(p.column());
            if (column == null) {
                continue;
            }
            if (p.kind() == Kind.EQUALITY) {
                equality.add(p.column());
            } else if (range == null && p.kind() == Kind.RANGE) {
                range = new IndexColumn(p.column(), null);
            } else if (range == null && p.kind() == Kind.LIKE && p.paramIndex() > 0 && shapes.prefix(p.paramIndex())) {
                boolean cCollation = column.collation() != null && C_COLLATIONS.contains(column.collation());
                range = new IndexColumn(p.column(), cCollation ? null : PATTERN_OPS);
            }
        }
        if (range != null && equality.contains(range.name())) {
            range = null;
        }
        List<IndexColumn> indexColumns = new ArrayList<>();
        equality.forEach(name -> indexColumns.add(new IndexColumn(name, null)));
        if (range != null) {
            indexColumns.add(range);
        }
        if (indexColumns.isEmpty()) {
            return Advice.none("no equality, range or prefix LIKE predicate in the filter");
        }
        for (Index index : existing) {
            if (covers(index, indexColumns, equality.size())) {
                return Advice.none("existing index " + index.name() + " already covers the columns");
            }
        }
        return new Advice(Optional.of(new IndexCandidate(List.copyOf(indexColumns), equality.size(),
                ddl(table, indexColumns))), null);
    }

    /**
     * True if the index's leading key columns are the equality columns (in any order) followed by the range column,
     * with operator classes that support the predicates: pattern operator classes for a pattern column, a
     * non-pattern class for a plain range column (pattern classes have no {@code <}, {@code >}).
     */
    static boolean covers(Index index, List<IndexColumn> wanted, int equalityColumns) {
        if (!index.valid() || index.partial() || !"btree".equals(index.accessMethod())
                || index.columns().size() < wanted.size()) {
            return false;
        }
        Set<String> leadingEquality = new HashSet<>();
        for (int i = 0; i < equalityColumns; i++) {
            leadingEquality.add(index.columns().get(i));
        }
        Set<String> wantedEquality = new HashSet<>();
        wanted.subList(0, equalityColumns).forEach(c -> wantedEquality.add(c.name()));
        if (!leadingEquality.equals(wantedEquality)) {
            return false;
        }
        if (wanted.size() > equalityColumns) {
            IndexColumn range = wanted.get(equalityColumns);
            String column = index.columns().get(equalityColumns);
            boolean patternClass = PATTERN_OPCLASSES.contains(index.opclasses().get(equalityColumns));
            boolean wantsPattern = PATTERN_OPS.equals(range.opclass());
            return range.name().equals(column) && patternClass == wantsPattern;
        }
        return true;
    }

    static String ddl(Table table, List<IndexColumn> columns) {
        StringBuilder name = new StringBuilder("qopt_").append(table.name());
        List<String> parts = new ArrayList<>();
        for (IndexColumn c : columns) {
            name.append('_').append(c.name());
            parts.add(quote(c.name()) + (c.opclass() == null ? "" : " " + c.opclass()));
        }
        name.append(columns.get(columns.size() - 1).opclass() == null ? "_idx" : "_pattern_idx");
        String indexName = name.toString().toLowerCase().replaceAll("[^a-z0-9_]", "_");
        if (indexName.length() > 63) {
            indexName = indexName.substring(0, 63);
        }
        return "CREATE INDEX " + indexName + " ON " + quote(table.schema()) + "." + quote(table.name())
                + " (" + String.join(", ", parts) + ")";
    }

    static String quote(String identifier) {
        return SIMPLE_IDENTIFIER.matcher(identifier).matches() ? identifier
                : "\"" + identifier.replace("\"", "\"\"") + "\"";
    }
}
