package io.github.akulebyakin.qopt.api.problem.service;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;

/**
 * Title, summary and place in code of a problem, built from the stored evidence because the analysis stores no
 * free-text title (ported from the platform's {@code Labels} and {@code ProblemBrowser}). Also used by the suggestion
 * feature for {@code problemTitle}. The texts are data of the contract (English), not translated interface text.
 */
public final class ProblemTexts {

    private static final Pattern FROM_TABLE = Pattern.compile("\\bfrom\\s+([A-Za-z_][\\w.]*)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern READ_QUERY = Pattern.compile("^\\s*\\(?\\s*(select|with)\\b",
            Pattern.CASE_INSENSITIVE);

    private ProblemTexts() {
    }

    /**
     * Title, e.g. "Repeated queries on visits" or "Full scan of owners".
     *
     * @param scannedTable table of the full-scan evidence; when null, the first table after {@code FROM} in the query
     */
    public static String title(ProblemType type, String statementSql, String scannedTable) {
        String table = scannedTable != null ? scannedTable : firstTable(statementSql);
        return switch (type) {
            case N_PLUS_ONE -> table == null ? "Repeated queries" : "Repeated queries on " + table;
            case FULL_SCAN -> table == null ? "Full table scan" : "Full scan of " + table;
            case REPEATED_QUERY -> table == null ? "Identical query repeated" : "Identical query repeated on " + table;
            case CHATTY_REQUEST -> "Too many statements per request";
            case WRITE_ONE_BY_ONE -> "Writes without batching";
            case SEQUENCE_PER_ROW -> "Sequence call per new row";
            case PAGE_COUNT_SCAN -> table == null ? "Page count scans a table" : "Page count scans " + table;
            case UNBOUNDED_RESULT -> table == null ? "Unbounded result" : "Unbounded result from " + table;
            case DUPLICATE_INDEX -> "Duplicate index";
            case EAGER_FETCH -> table == null ? "Eager association" : "Eager association loads " + table;
            case IN_MEMORY_PAGINATION -> "Pagination in memory";
            case OPEN_SESSION_IN_VIEW -> "Open Session in View";
        };
    }

    /**
     * One-line summary: "14 repeated queries per request" (N+1) or "about 100,010 rows read" (full scan); without
     * evidence the long name of the type.
     */
    public static String summary(ProblemType type, Integer repeatMax, Double tableRows) {
        if (type == ProblemType.N_PLUS_ONE) {
            return repeatMax == null ? "Repeated queries (N+1)" : repeatMax + " repeated queries per request";
        }
        if (type != ProblemType.FULL_SCAN) {
            return checkSummary(type);
        }
        return tableRows == null ? "Full table scan"
                : "about " + NumberFormat.getIntegerInstance(Locale.ENGLISH).format(Math.round(tableRows))
                        + " rows read";
    }

    /** The one-line description of a check of the catalog (ADR 0050); the facts are in the detail. */
    static String checkSummary(ProblemType type) {
        return switch (type) {
            case REPEATED_QUERY -> "The same SELECT runs more than once in one request";
            case CHATTY_REQUEST -> "Many SQL statements per request of this endpoint";
            case WRITE_ONE_BY_ONE -> "One write per row without JDBC batching";
            case SEQUENCE_PER_ROW -> "One sequence call per generated id";
            case PAGE_COUNT_SCAN -> "Every page view counts a large table";
            case UNBOUNDED_RESULT -> "Many rows without LIMIT (planner estimate)";
            case DUPLICATE_INDEX -> "Two indexes with the same definition";
            case EAGER_FETCH -> "An association is always loaded with its owner (FetchType.EAGER)";
            case IN_MEMORY_PAGINATION -> "A page is cut in memory after reading every row";
            case OPEN_SESSION_IN_VIEW -> "Lazy loading can run while the view renders";
            case N_PLUS_ONE, FULL_SCAN -> throw new IllegalArgumentException(type + " has its own summary");
        };
    }

    /** {@code Class.method()} of the place in code, or null when no application frame was recorded. */
    public static String placeInCode(String className, String methodName) {
        if (className == null) {
            return null;
        }
        String simple = className.substring(className.lastIndexOf('.') + 1);
        return methodName == null ? simple : simple + "." + methodName + "()";
    }

    /** True when the statement only reads ({@code SELECT} or {@code WITH}); replay is SELECT-only (ADR 0005, I-06). */
    public static boolean isReadQuery(String sql) {
        return sql != null && READ_QUERY.matcher(sql).find();
    }

    /**
     * True when a suggestion cannot be verified because its statement changes data (I-06). A batch write suggestion
     * is the exception: its INSERTs are replayed in rolled-back runs (ADR 0066).
     */
    public static boolean changesData(RecommendationKind kind, String sql) {
        return kind != RecommendationKind.BATCH_WRITE && !isReadQuery(sql);
    }

    static String firstTable(String sql) {
        if (sql == null) {
            return null;
        }
        Matcher matcher = FROM_TABLE.matcher(sql);
        return matcher.find() ? matcher.group(1) : null;
    }
}
