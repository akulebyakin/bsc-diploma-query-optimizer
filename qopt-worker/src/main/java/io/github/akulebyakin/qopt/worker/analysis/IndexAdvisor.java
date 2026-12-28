package io.github.akulebyakin.qopt.worker.analysis;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Column;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Index;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Table;
import io.github.akulebyakin.qopt.worker.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.worker.analysis.FilterPredicates.Predicate;

/**
 * US3.1: derives a btree index from the predicates of a sequential scan's filter. Equality columns come first, then
 * the first range column (a btree can use only one range column for its index condition, so further range columns
 * are left out). A prefix {@code LIKE} (at least one observed value with a trailing and no leading {@code %}, see
 * {@link LikeShapes}, or a constant prefix pattern) is a range column; under a collation that does not sort by bytes or
 * code points (not libc {@code C}/{@code POSIX}, not builtin) a default btree cannot serve it, so the column gets the
 * pattern operator class of its type ({@code text_pattern_ops}, {@code varchar_pattern_ops},
 * {@code bpchar_pattern_ops}); other types, e.g. {@code citext}, get no index and a reason. Other {@code LIKE}
 * patterns are not indexable by a btree and are left out. A column that the filter converts to another type
 * ({@code (status)::text = $1}) is left out too, with a reason: an index on the plain column cannot serve it. No index
 * is proposed when equality predicates alone keep a large part of the table ({@link #MAX_MATCHING_PART}), nor when an
 * existing valid, non-partial btree index already covers the columns. A scan whose filter gives no index is judged by
 * the join above it ({@link #adviseJoin}).
 */
public final class IndexAdvisor {

    private static final Map<String, String> PATTERN_OPCLASS_BY_TYPE = Map.of(
            "text", "text_pattern_ops", "varchar", "varchar_pattern_ops", "bpchar", "bpchar_pattern_ops");
    private static final Set<String> PATTERN_OPCLASSES = Set.copyOf(PATTERN_OPCLASS_BY_TYPE.values());
    private static final int MAX_IDENTIFIER = 63;

    /**
     * Part of the table from which an index on equality columns is not proposed. With a quarter of the rows matching,
     * practically every page holds one of them, so an index scan reads the whole table and the index on top. Only
     * equality predicates are judged: for a range with a parameter the planner has no estimate but a fixed 1/3.
     */
    static final double MAX_MATCHING_PART = 0.25;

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
     * of all executions with a value shape for that parameter, and, as an optional third element, how many bound a
     * value with a leading {@code %}. One prefix execution is enough for a candidate: the index helps those
     * executions, and whether it helps the whole workload is for verification to decide (US4.1).
     */
    public record LikeShapes(Map<Integer, long[]> prefixAndTotalByParam) {

        boolean prefix(int paramIndex) {
            long[] counts = prefixAndTotalByParam.get(paramIndex);
            return counts != null && counts[0] > 0;
        }

        /** True when at least one execution bound a pattern with a leading wildcard ({@code '%...'}). */
        boolean leadingWildcard(int paramIndex) {
            long[] counts = prefixAndTotalByParam.get(paramIndex);
            return counts != null && counts.length > 2 && counts[2] > 0;
        }
    }

    private IndexAdvisor() {
    }

    public static Advice advise(Table table, List<Predicate> predicates, Map<String, Column> columns,
                                LikeShapes shapes, List<Index> existing) {
        return advise(table, predicates, columns, shapes, existing, 0);
    }

    /** @param matchingRows rows the planner expects to pass the whole filter; 0 when unknown */
    public static Advice advise(Table table, List<Predicate> predicates, Map<String, Column> columns,
                                LikeShapes shapes, List<Index> existing, double matchingRows) {
        Set<String> equality = new LinkedHashSet<>();
        IndexColumn range = null;
        String skipped = null;
        for (Predicate p : predicates) {
            Column column = columns.get(p.column());
            if (column == null) {
                continue;
            }
            if (!column.indexableAs(p.castType())) {
                skipped = castReason(p, column, existing);
                continue;
            }
            if (p.kind() == Kind.EQUALITY) {
                equality.add(p.column());
            } else if (range == null && p.kind() == Kind.RANGE) {
                range = new IndexColumn(p.column(), null);
            } else if (p.kind() == Kind.LIKE && !prefix(p, shapes) && p.paramIndex() > 0
                    && shapes.leadingWildcard(p.paramIndex())) {
                if (skipped == null) {
                    skipped = "a pattern with a leading wildcard (LIKE '%...') on " + p.column()
                            + " cannot use a B-tree index";
                }
            } else if (range == null && p.kind() == Kind.LIKE && prefix(p, shapes)) {
                if (column.cLikeCollation()) {
                    range = new IndexColumn(p.column(), null);
                } else {
                    String opclass = PATTERN_OPCLASS_BY_TYPE.get(column.baseType());
                    if (opclass == null) {
                        skipped = "prefix LIKE on " + p.column() + " of type " + column.baseType()
                                + " has no pattern operator class"
                                + ("citext".equals(column.baseType()) ? " (citext compares case-insensitively)" : "");
                    } else {
                        range = new IndexColumn(p.column(), opclass);
                    }
                }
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
            return Advice.none(skipped != null ? skipped : "no equality, range or prefix LIKE predicate in the filter");
        }
        double part = table.estimatedRows() > 0 ? matchingRows / table.estimatedRows() : 0;
        if (range == null && part >= MAX_MATCHING_PART) {
            return Advice.none(largePartReason(table, predicates, indexColumns, columns, part));
        }
        for (Index index : existing) {
            if (covers(index, indexColumns, equality.size())) {
                return Advice.none("existing index " + index.name() + " already covers the columns"
                        + (skipped == null ? "" : "; " + skipped));
            }
        }
        return new Advice(Optional.of(new IndexCandidate(List.copyOf(indexColumns), equality.size(),
                ddl(table, indexColumns))), skipped);
    }

    /**
     * An index on the columns a join compares, so that the planner can look up the rows of the scanned table for each
     * row of the other input. It is proposed only when both the lookups and the joined rows are a small part of the
     * table ({@link #MAX_MATCHING_PART}); otherwise reading the table once is the better plan.
     */
    static Advice adviseJoin(Table table, PlanParser.Join join, Map<String, Column> columns, List<Index> existing) {
        for (Predicate p : join.columns()) {
            Column column = columns.get(p.column());
            if (column != null && !column.indexableAs(p.castType())) {
                return Advice.none("the join converts " + p.column() + " from " + column.baseType() + " to "
                        + p.castType() + ", so an index on it cannot be used. Give both columns of the join the same"
                        + " type");
            }
        }
        Advice advice = advise(table, join.columns(), columns, new LikeShapes(Map.of()), existing, 0);
        double part = table.estimatedRows() > 0 ? Math.max(join.otherRows(), join.rows()) / table.estimatedRows() : 0;
        if (advice.candidate().isEmpty() || part < MAX_MATCHING_PART) {
            return advice;
        }
        return Advice.none("the join needs about " + Math.round(Math.min(1, part) * 100) + "% of the table, so an index"
                + " on " + String.join(", ", advice.candidate().get().columns().stream().map(IndexColumn::name)
                        .toList()) + " would not be faster than reading the table");
    }

    /** Why a converted column gets no index, and what makes the condition usable for one. */
    private static String castReason(Predicate p, Column column, List<Index> existing) {
        String name = p.column();
        String index = existing.stream().filter(i -> i.valid() && !i.columns().isEmpty()
                        && name.equals(i.columns().get(0))).map(Index::name).findFirst()
                .map(i -> "index " + i).orElse("an index on " + name);
        String converted = "the filter converts " + name + " from " + column.baseType() + " to " + p.castType()
                + ", so " + index + " cannot be used. ";
        if (!column.blockingCasts().isEmpty()) {
            return converted + "Two changes in one release: drop the implicit cast ("
                    + column.blockingCasts().stream().map(c -> "DROP CAST (" + c + ")").collect(Collectors.joining("; "))
                    + ") and bind the parameter as " + column.baseType()
                    + " (Hibernate: @JdbcTypeCode(SqlTypes.NAMED_ENUM) on the attribute). One change alone breaks the"
                    + " query: with the cast PostgreSQL cannot choose the operator, and without it a text parameter has"
                    + " none. First check what else relies on the cast";
        }
        String reason = converted + "Compare " + name + " without the conversion: bind the parameter as "
                + column.baseType();
        // enum_out is not IMMUTABLE, so PostgreSQL refuses an index on enum::text
        return column.enumType()
                ? reason + " (Hibernate: @JdbcTypeCode(SqlTypes.NAMED_ENUM) on the attribute)"
                : reason + ", or, if the conversion is immutable, create an index on ((" + name + ")::"
                        + p.castType() + ")";
    }

    /**
     * The planner's estimate for a parameter is the average over the values, and the collector does not send the value
     * (ADR 0004). With uneven values the reason says so and names the index that helps a rare one (ADR 0105).
     */
    private static String largePartReason(Table table, List<Predicate> predicates, List<IndexColumn> indexColumns,
                                          Map<String, Column> columns, double part) {
        String names = String.join(", ", indexColumns.stream().map(IndexColumn::name).toList());
        String reason = "about " + percent(part) + " of the table matches the condition on " + names;
        String result = ", so an index would not be faster than reading the table";
        Column column = columns.get(indexColumns.getFirst().name());
        boolean parameter = predicates.stream().anyMatch(p -> p.column().equals(column.name()) && p.paramIndex() > 0);
        if (indexColumns.size() > 1 || !parameter) {
            return reason + result;
        }
        Column.Shares shares = column.shares();
        String partial = "CREATE INDEX ON " + quote(table.schema()) + "." + quote(table.name()) + " ("
                + quote(column.name()) + ") WHERE " + quote(column.name()) + " = <value>";
        if (shares == null) {
            return "bool".equals(column.baseType()) || column.enumType()
                    ? reason + result + ". If one of the values is rare, a partial index for that value can help: "
                            + partial
                    : reason + result;
        }
        if (shares.rarest() >= MAX_MATCHING_PART) {
            return reason + result;
        }
        return reason + " on average. qopt does not see which value the query looks for: the most common one fills "
                + percent(shares.mostCommon()) + " of the table, the rarest " + percent(shares.rarest())
                + ". For a rare value create a partial index: " + partial + ". For the most common one no index helps";
    }

    /** With one decimal below 10%, where whole numbers hide the difference. */
    private static String percent(double part) {
        double value = Math.min(1, part) * 100;
        return (value >= 10 ? String.valueOf(Math.round(value)) : String.format(Locale.ROOT, "%.1f", value)) + "%";
    }

    /** A prefix pattern: a parameter with a prefix-shaped execution, or a constant such as the planning literal. */
    private static boolean prefix(Predicate p, LikeShapes shapes) {
        return p.paramIndex() > 0 ? shapes.prefix(p.paramIndex()) : p.prefixPatternConstant();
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
            boolean wantsPattern = range.opclass() != null;
            return range.name().equals(column) && patternClass == wantsPattern;
        }
        return true;
    }

    /**
     * {@code CREATE INDEX} with all identifiers quoted (reserved words such as {@code order} stay valid). A name over
     * 63 characters is cut and ends with a hash of the full name, so that different long names stay different.
     */
    public static String ddl(Table table, List<IndexColumn> columns) {
        StringBuilder name = new StringBuilder("qopt_").append(table.name());
        List<String> parts = new ArrayList<>();
        for (IndexColumn c : columns) {
            name.append('_').append(c.name());
            parts.add(quote(c.name()) + (c.opclass() == null ? "" : " " + c.opclass()));
        }
        name.append(columns.get(columns.size() - 1).opclass() == null ? "_idx" : "_pattern_idx");
        String indexName = name.toString().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        if (indexName.length() > MAX_IDENTIFIER) {
            indexName = indexName.substring(0, MAX_IDENTIFIER - 9) + "_"
                    + StatementFingerprint.sha256(indexName).substring(0, 8);
        }
        return "CREATE INDEX " + quote(indexName) + " ON " + quote(table.schema()) + "." + quote(table.name())
                + " (" + String.join(", ", parts) + ")";
    }

    static String quote(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }
}
