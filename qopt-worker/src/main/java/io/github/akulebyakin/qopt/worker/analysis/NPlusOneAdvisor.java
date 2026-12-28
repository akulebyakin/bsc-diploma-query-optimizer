package io.github.akulebyakin.qopt.worker.analysis;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;

/**
 * US3.2: an ORM-level fix for an N+1 finding, derived from the SQL text. The child table and foreign key column come
 * from the repeated statement's {@code where alias.fk = ?}; the parent table from the foreign key in the analysis
 * database if available, otherwise from the first table of the parent statement. Entity and association names are not
 * visible in SQL, so the association is named by table and foreign key (the cut-order fallback of PLAN.md). The SQL
 * after-variant replaces {@code alias.fk = ?} with an {@code IN} list (ADR 0005), written with the marker
 * {@value #IDS_MARKER} that {@link #expand} turns into {@code n} placeholders.
 *
 * <p>The ORM changes follow the shared contract {@link OrmChange} (ADR 0033): the target is the association, the
 * snippet only code that can be pasted; the explanation of where each snippet goes is in the summary.
 */
public final class NPlusOneAdvisor {

    public static final String IDS_MARKER = "{ids}";

    private static final Set<String> NOT_AN_ALIAS = Set.of("where", "join", "left", "right", "inner", "outer", "full",
            "cross", "on", "order", "group", "limit", "offset", "fetch", "for", "union", "having", "window", "natural");
    private static final String IDENT = "(?:\"(?:[^\"]|\"\")++\"|[A-Za-z_][A-Za-z0-9_$]*+)";
    private static final Pattern FROM = Pattern.compile(
            "\\bfrom\\s+((?:" + IDENT + "\\.)?" + IDENT + ")(?:\\s+(?:as\\s+)?(" + IDENT + "))?",
            Pattern.CASE_INSENSITIVE);
    /** {@code count(*)}, {@code max(v.visit_date)}, {@code sum(coalesce(a, b)) as total}. */
    private static final String AGGREGATE_CALL = "(?:count|sum|min|max|avg)\\s*\\([^()]*+(?:\\([^()]*+\\)[^()]*+)*+\\)"
            + "(?:\\s+(?!from\\b)(?:as\\s+)?" + IDENT + ")?+";
    private static final Pattern WHERE = Pattern.compile("\\bwhere\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern FK_EQUALS = Pattern.compile(
            "((?:(" + IDENT + ")\\.)?(" + IDENT + ")\\s*=\\s*\\?)", Pattern.CASE_INSENSITIVE);
    // what may follow "where fk = ?" for a safe IN rewrite: nothing, or an ORDER BY without row limits
    private static final Pattern SAFE_TAIL = Pattern.compile("^\\s*(?:order\\s+by\\s+[^?]*)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ROW_LIMIT = Pattern.compile("\\b(?:limit|offset|fetch)\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern AGGREGATE = Pattern.compile(
            "^\\s*select\\s+(" + AGGREGATE_CALL + "(?:\\s*,\\s*" + AGGREGATE_CALL + ")*+)\\s+from\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern GROUP_BY = Pattern.compile("\\bgroup\\s+by\\b", Pattern.CASE_INSENSITIVE);

    /**
     * Everything a later verification needs, plus the text shown to the developer. {@code batchSize} is null when one
     * statement reads all ids.
     */
    public record Fix(String childTable, String fkColumn, String parentTable, String association, Integer batchSize,
                      String beforeSql, String afterSqlTemplate, String afterSqlNote, String parentSql,
                      List<OrmChange> ormChanges, String summary) {
    }

    /** First table of a statement and its alias (null if none). */
    record TableRef(String table, String alias) {
    }

    private NPlusOneAdvisor() {
    }

    /**
     * @param referencedTable table referenced by the foreign key in the analysis database, if known
     * @return empty if the repeated statement has no {@code [alias.]column = ?} on its first table in its WHERE clause;
     *         the after-variant is null (with a note) unless that equality is the only predicate and only an
     *         {@code ORDER BY} without row limits follows
     */
    public static Optional<Fix> advise(NPlusOneFinding finding, Optional<String> referencedTable) {
        return advise(finding, referencedTable, false, null);
    }

    /**
     * The fix for the side of a one-to-one association without the foreign key (ADR 0105). Hibernate loads it one by
     * one whatever the batch size is, so the query of its owner has to load it.
     *
     * @param inverse the association that the repeated statement loads
     */
    public static Optional<Fix> adviseOneToOne(NPlusOneFinding finding, Optional<String> referencedTable,
                                               AssociationMapping inverse) {
        return advise(finding, referencedTable, false, inverse);
    }

    /**
     * The fix for rows loaded one by one by their own primary key, as {@code findById} in a loop does (ADR 0098): one
     * query for all ids. There is no parent and no association, so batch fetching and {@code JOIN FETCH} do not apply.
     */
    public static Optional<Fix> adviseById(NPlusOneFinding finding) {
        return advise(finding, Optional.empty(), true, null);
    }

    private static Optional<Fix> advise(NPlusOneFinding finding, Optional<String> referencedTable, boolean byId,
                                        AssociationMapping inverse) {
        Optional<TableRef> child = firstTable(finding.sql());
        if (child.isEmpty()) {
            return Optional.empty();
        }
        Matcher where = WHERE.matcher(finding.sql());
        if (!where.find()) {
            return Optional.empty();
        }
        Matcher fk = FK_EQUALS.matcher(finding.sql());
        String childAlias = child.get().alias();
        String childName = unqualified(child.get().table());
        String qualifier = null;
        boolean found = false;
        int from = where.end();
        while (fk.find(from)) {
            qualifier = fk.group(2);
            if (qualifier == null || qualifier.equalsIgnoreCase(childAlias) || qualifier.equalsIgnoreCase(childName)) {
                found = true;
                break;
            }
            from = fk.end(); // the compared column belongs to a joined table
        }
        if (!found) {
            return Optional.empty();
        }
        String fkColumn = unquote(fk.group(3));
        String childTable = childName;
        String parentTable = referencedTable
                .or(() -> finding.parentSql() == null ? Optional.empty()
                        : firstTable(finding.parentSql()).map(t -> unqualified(t.table())))
                .orElse(null);
        String column = (qualifier == null ? "" : qualifier + ".") + fk.group(3);
        boolean aggregate = isAggregate(finding.sql());
        String afterSql = null;
        String afterNote = null;
        String tail = finding.sql().substring(fk.end(1));
        if (ROW_LIMIT.matcher(tail).find()) {
            afterNote = "no IN after-variant: LIMIT, OFFSET or FETCH would apply to the whole batch, not per parent";
        } else if (!finding.sql().substring(where.end(), fk.start(1)).isBlank() || !SAFE_TAIL.matcher(tail).matches()) {
            afterNote = "no IN after-variant: " + fk.group(3) + " = ? is not the only predicate, or the statement has"
                    + " clauses other than ORDER BY after it, so the rewrite could change the result";
        } else {
            afterSql = finding.sql().substring(0, fk.start(1)) + column + " in (" + IDS_MARKER + ")" + tail;
            if (aggregate) {
                Matcher list = AGGREGATE.matcher(finding.sql());
                list.find();
                afterSql = afterSql.substring(0, list.start(1)) + column + ", " + afterSql.substring(list.start(1))
                        .stripTrailing() + " group by " + column;
            }
        }
        int batchSize = batchSize(finding.repeatMax());
        String association = (parentTable == null ? "?" : parentTable) + " -> " + childTable + "." + fkColumn;
        String location = location(finding.location());
        String unit = EndpointKind.unitOf(finding.endpoint());

        if (aggregate) {
            // one value per parent row: @BatchSize and JOIN FETCH load entities and change nothing here (ADR 0071)
            String snippet = afterSql == null ? "group by " + column : afterSql.replace(IDS_MARKER, ":ids");
            return Optional.of(new Fix(childTable, fkColumn, parentTable, association, batchSize, finding.sql(),
                    afterSql, afterNote, finding.parentSql(),
                    List.of(new OrmChange(OrmChange.GROUP_BY_QUERY, association, snippet)),
                    "N+1 on " + association + ": up to " + finding.repeatMax() + " aggregate queries per " + unit + " at "
                            + location + "; read all values with one query and GROUP BY " + column
                            + (finding.ownTransactions() ? ", before the loop" : "")));
        }
        if (finding.ownTransactions()) {
            // neither @BatchSize nor JOIN FETCH reaches over the end of a transaction (ADR 0105)
            String key = childTable + "." + fkColumn;
            return Optional.of(new Fix(childTable, fkColumn, null, key, null, finding.sql(), afterSql, afterNote, null,
                    List.of(new OrmChange(OrmChange.FIND_ALL_BY_ID, key,
                            byId ? "findAllById(ids)" : "where " + fkColumn + " in (:ids)")),
                    childTable + " is read by " + fkColumn + " up to " + finding.repeatMax() + " times per " + unit
                            + " at " + location + ", each time in its own transaction. This can be on purpose, so that"
                            + " one error does not stop the rest; then change nothing. Otherwise read the rows once"
                            + " before the loop with one query for all ids. @BatchSize and JOIN FETCH cannot help"
                            + " here"));
        }
        if (byId) {
            String key = childTable + "." + fkColumn;
            return Optional.of(new Fix(childTable, fkColumn, null, key, null, finding.sql(), afterSql, afterNote, null,
                    List.of(new OrmChange(OrmChange.FIND_ALL_BY_ID, key, "findAllById(ids)")),
                    childTable + " is loaded by id up to " + finding.repeatMax() + " times per " + unit + " at "
                            + location + "; load all ids with one query: findAllById(ids), or where " + fkColumn
                            + " in (:ids)"));
        }
        if (inverse != null) {
            String owner = inverse.entity().substring(Math.max(inverse.entity().lastIndexOf('.'),
                    inverse.entity().lastIndexOf('$')) + 1);
            String attribute = inverse.attribute();
            return Optional.of(new Fix(childTable, fkColumn, parentTable, association, null, finding.sql(), afterSql,
                    afterNote, finding.parentSql(), List.of(
                            new OrmChange(OrmChange.JOIN_FETCH, association, "left join fetch "
                                    + owner.substring(0, 1).toLowerCase(Locale.ROOT) + owner.substring(1) + "."
                                    + attribute),
                            new OrmChange(OrmChange.ENTITY_GRAPH, association,
                                    "@EntityGraph(attributePaths = \"" + attribute + "\")")),
                    "N+1 on " + association + ": up to " + finding.repeatMax() + " statements per " + unit + " at "
                            + location + "; load " + owner + "." + attribute + " in the query that reads " + owner
                            + ", by JOIN FETCH or @EntityGraph. The foreign key of this one-to-one is in " + childTable
                            + ", so Hibernate loads it one by one: @BatchSize and hibernate.default_batch_fetch_size"
                            + " have no effect"));
        }
        String parent = parentTable == null ? "(parent)" : parentTable;
        List<OrmChange> changes = new ArrayList<>();
        changes.add(new OrmChange(OrmChange.BATCH_SIZE, association, "@BatchSize(size = " + batchSize + ")"));
        changes.add(new OrmChange(OrmChange.DEFAULT_BATCH_FETCH_SIZE, association,
                "spring.jpa.properties.hibernate.default_batch_fetch_size=" + batchSize));
        // JPQL names entities and attributes; the worker knows only tables, so the parent table stands for the
        // alias of the parent entity and the child table for its collection (said in the summary)
        changes.add(new OrmChange(OrmChange.JOIN_FETCH, association,
                "left join fetch " + (parentTable == null ? "parent" : parentTable) + "." + childTable));
        String summary = "N+1 on " + association + ": up to " + finding.repeatMax() + " statements per " + unit + " at "
                + location + "; batch the loads with @BatchSize(size = " + batchSize + ") on the " + childTable
                + " collection of the " + parent + " entity, or with hibernate.default_batch_fetch_size, or read them"
                + " by JOIN FETCH in that query (entity association not inferred from SQL; named by table and foreign"
                + " key)";
        return Optional.of(new Fix(childTable, fkColumn, parentTable, association, batchSize, finding.sql(), afterSql,
                afterNote, finding.parentSql(), List.copyOf(changes), summary));
    }

    /** The after-variant with {@code n} placeholders in the {@code IN} list. */
    public static String expand(String afterSqlTemplate, int n) {
        if (n < 1) {
            throw new IllegalArgumentException("n must be at least 1");
        }
        return afterSqlTemplate.replace(IDS_MARKER, String.join(", ", java.util.Collections.nCopies(n, "?")));
    }

    /** Next power of two at or above the largest repeat count, between 16 and 256. */
    static int batchSize(int repeatMax) {
        int size = 16;
        while (size < repeatMax && size < 256) {
            size *= 2;
        }
        return size;
    }

    /** True for a query that returns only aggregates of the whole result, such as {@code select count(*) from t}. */
    static boolean isAggregate(String sql) {
        return AGGREGATE.matcher(sql).find() && !GROUP_BY.matcher(sql).find();
    }

    /** First table of a statement, without schema and quotes. */
    static Optional<String> firstTableName(String sql) {
        return firstTable(sql).map(t -> unqualified(t.table()));
    }

    static Optional<TableRef> firstTable(String sql) {
        Matcher m = FROM.matcher(sql);
        if (!m.find()) {
            return Optional.empty();
        }
        String alias = m.group(2);
        if (alias != null && NOT_AN_ALIAS.contains(alias.toLowerCase())) {
            alias = null;
        }
        return Optional.of(new TableRef(m.group(1), alias));
    }

    private static String unqualified(String table) {
        int dot = table.lastIndexOf('.');
        return unquote(dot < 0 ? table : table.substring(dot + 1));
    }

    private static String unquote(String identifier) {
        return identifier.startsWith("\"") ? identifier.substring(1, identifier.length() - 1).replace("\"\"", "\"")
                : identifier;
    }

    private static String location(StatementRow.Location location) {
        if (location == null || !location.known()) {
            return "an unknown code location";
        }
        String simpleName = location.className().substring(location.className().lastIndexOf('.') + 1);
        return simpleName + "." + location.methodName() + "()"
                + (location.lineNumber() == null || location.lineNumber() < 0 ? "" : ":" + location.lineNumber());
    }
}
