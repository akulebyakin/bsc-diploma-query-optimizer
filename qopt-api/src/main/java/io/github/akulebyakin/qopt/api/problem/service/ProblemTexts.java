package io.github.akulebyakin.qopt.api.problem.service;

import java.text.NumberFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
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

    private static final Pattern COUNT_QUERY = Pattern.compile("^\\s*select\\s+count\\s*\\(", Pattern.CASE_INSENSITIVE);
    private static final Pattern LITERAL = Pattern.compile("'(?:[^']|'')*'");
    private static final Pattern CAST = Pattern.compile("::(?:\"[^\"]+\"|character varying|bit varying|double precision"
            + "|time(?:stamp)? with(?:out)? time zone|[a-z_][\\w.]*)(?:\\(\\d+(?:,\\d+)?\\))?(?:\\[\\])?");
    /** A name that is no parameter, no alias before a dot and no function before a parenthesis. */
    private static final Pattern COLUMN = Pattern.compile(
            "(?<![\\w$\"])(\"[^\"]+\"|[A-Za-z_]\\w*+)(?!\\s*\\(|\\.)");
    private static final Set<String> FILTER_WORDS = Set.of("AND", "OR", "NOT", "IS", "NULL", "TRUE", "FALSE", "ANY",
            "ALL", "IN", "LIKE", "BETWEEN", "DISTINCT", "FROM", "ARRAY", "CASE", "WHEN", "THEN", "ELSE", "END",
            "COLLATE", "CURRENT_DATE", "CURRENT_TIMESTAMP", "UNKNOWN");
    private static final int TITLE_COLUMNS = 2;

    private ProblemTexts() {
    }

    /**
     * What the title of a problem is built from: always the finding's own evidence, never the first table of the query
     * when the evidence names another one (ADR 0074).
     *
     * @param scannedTable table of the full-scan evidence, else null
     * @param scanFilter   filter of the full-scan evidence as the plan shows it, else null
     * @param subject      association, collection, index or table of the facts of a catalog check, with the
     *                     service if the project has several (ADR 0098), else null
     * @param endpoint     endpoint or background work the problem was found in (ADR 0086), or null
     */
    public record Evidence(String scannedTable, String scanFilter, String subject, String endpoint) {
    }

    /** Title, e.g. "Same query repeated: visits", "Search without an index: orders by status" or "Eager association Job.order". */
    public static String title(ProblemType type, String statementSql, Evidence evidence) {
        String subject = evidence.subject();
        String table = evidence.scannedTable() != null ? evidence.scannedTable()
                : subject != null ? subject : firstTable(statementSql);
        return switch (type) {
            case N_PLUS_ONE -> with("Same query repeated", ": ", table);
            case FULL_SCAN -> table == null ? "Search without an index" : "Search without an index: " + table
                    + by(evidence.scanFilter()) + (isCount(statementSql) ? " (count)" : "");
            case REPEATED_QUERY -> with("Identical query repeated", " on ", table);
            case CHATTY_REQUEST -> "Too many queries per " + EndpointKind.unitOf(evidence.endpoint());
            case WRITE_ONE_BY_ONE -> "Writes without batching";
            case SEQUENCE_PER_ROW -> "Sequence call per new row";
            case PAGE_COUNT_SCAN -> with("Page count scans", " ", table == null ? "a table" : table);
            case UNBOUNDED_RESULT -> with("Unbounded result", " from ", table);
            case DUPLICATE_INDEX -> with("Duplicate index", " ", subject);
            case EAGER_FETCH -> with("Eager association", " ", subject);
            case IN_MEMORY_PAGINATION -> with("Pagination in memory", " of ", subject);
            case OPEN_SESSION_IN_VIEW -> with("Open Session in View", " in ", subject);
            case HELD_CONNECTION -> "Connection held without SQL";
            case ROWS_READ_AGAIN -> with("Same rows read again", " from ", table);
            case FK_WITHOUT_INDEX -> with("Foreign key without index", " on ", subject);
        };
    }

    /** What to do about a problem without a ready suggestion, in a few words, e.g. "Add pagination" (ADR 0111). */
    public static String fixTitle(ProblemType type) {
        return switch (type) {
            case N_PLUS_ONE -> "Load the rows in one query";
            case FULL_SCAN -> "Make the search use an index";
            case REPEATED_QUERY -> "Run the query once and reuse its result";
            case CHATTY_REQUEST -> "Send fewer queries";
            case WRITE_ONE_BY_ONE -> "Write the rows in batches";
            case SEQUENCE_PER_ROW -> "Take ids in blocks";
            case PAGE_COUNT_SCAN -> "Do not count all rows for a page";
            case UNBOUNDED_RESULT -> "Add pagination";
            case DUPLICATE_INDEX -> "Drop the duplicate index";
            case EAGER_FETCH -> "Load the association only when it is used";
            case IN_MEMORY_PAGINATION -> "Cut the page in the database";
            case OPEN_SESSION_IN_VIEW -> "Switch off Open Session in View";
            case HELD_CONNECTION -> "Move the slow work out of the transaction";
            case ROWS_READ_AGAIN -> "Skip rows that were read before";
            case FK_WITHOUT_INDEX -> "Add an index for the foreign key";
        };
    }

    /** {@link #fixTitle(ProblemType)} with the object of the problem, e.g. "Add pagination: owners". */
    public static String fixTitle(ProblemType type, String statementSql, Evidence evidence) {
        return type == ProblemType.CHATTY_REQUEST || type == ProblemType.HELD_CONNECTION ? fixTitle(type)
                : with(fixTitle(type), ": ", evidence.scannedTable() != null ? evidence.scannedTable()
                        : evidence.subject() != null ? evidence.subject() : firstTable(statementSql));
    }

    private static String with(String name, String link, String object) {
        return object == null ? name : name + link + object;
    }

    /** {@code " by status, type"}: the first columns of a plan filter; empty when it names none. */
    private static String by(String scanFilter) {
        List<String> columns = filterColumns(scanFilter);
        if (columns.isEmpty()) {
            return "";
        }
        String names = String.join(", ", columns.subList(0, Math.min(TITLE_COLUMNS, columns.size())));
        return " by " + names + (columns.size() > TITLE_COLUMNS ? ", ..." : "");
    }

    /**
     * Columns of a filter as {@code EXPLAIN} prints it, in order, each once: {@code ((status)::text = $1)} gives
     * {@code status}. Literals, casts, functions, table aliases and SQL words are left out; a filter with a subplan
     * gives none, because its text does not tell the columns of the two queries apart.
     */
    static List<String> filterColumns(String scanFilter) {
        if (scanFilter == null || scanFilter.contains("SubPlan")) {
            return List.of();
        }
        String text = CAST.matcher(LITERAL.matcher(scanFilter).replaceAll(" ")).replaceAll(" ");
        Set<String> columns = new LinkedHashSet<>();
        Matcher matcher = COLUMN.matcher(text);
        while (matcher.find()) {
            String name = matcher.group(1);
            if (!FILTER_WORDS.contains(name.toUpperCase(Locale.ROOT))) {
                columns.add(name.replace("\"", ""));
            }
        }
        return List.copyOf(columns);
    }

    private static boolean isCount(String sql) {
        return sql != null && COUNT_QUERY.matcher(sql).find();
    }

    /**
     * One-line summary: "14 repeated queries per request" (N+1) or "about 100,010 rows read" (full scan); without
     * evidence the long name of the type.
     */
    public static String summary(ProblemType type, Integer repeatMax, Double tableRows, String endpoint) {
        if (type == ProblemType.N_PLUS_ONE) {
            return repeatMax == null ? "Repeated queries (N+1)" : repeatMax + " repeated queries per "
                    + EndpointKind.unitOf(endpoint);
        }
        if (type != ProblemType.FULL_SCAN) {
            return checkSummary(type, endpoint);
        }
        return tableRows == null ? "Full table scan"
                : "about " + NumberFormat.getIntegerInstance(Locale.ENGLISH).format(Math.round(tableRows))
                        + " rows read";
    }

    /** The one-line description of a check of the catalog (ADR 0050); the facts are in the detail. */
    static String checkSummary(ProblemType type, String endpoint) {
        return switch (type) {
            case REPEATED_QUERY -> "The same SELECT runs more than once in one " + EndpointKind.unitOf(endpoint);
            case CHATTY_REQUEST -> "Many SQL statements per " + EndpointKind.unitOf(endpoint)
                    + (EndpointKind.of(endpoint) == EndpointKind.HTTP ? " of this endpoint" : "");
            case WRITE_ONE_BY_ONE -> "One write per row without JDBC batching";
            case SEQUENCE_PER_ROW -> "One sequence call per generated id";
            case PAGE_COUNT_SCAN -> "Every page view counts a large table";
            case UNBOUNDED_RESULT -> "Many rows without LIMIT (planner estimate)";
            case DUPLICATE_INDEX -> "Two indexes with the same definition";
            case EAGER_FETCH -> "Always loaded with its owner (FetchType.EAGER)";
            case IN_MEMORY_PAGINATION -> "Every row is read, then the page is cut in the application";
            case OPEN_SESSION_IN_VIEW -> "Lazy loading can run while the view renders";
            case HELD_CONNECTION -> "The connection waits while the application does something else";
            case ROWS_READ_AGAIN -> "Every run reads the rows of the run before and writes nothing";
            case FK_WITHOUT_INDEX -> "A join, filter or delete reads the whole table";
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

    /**
     * The place in code of a problem, or null for a problem of the schema or of a setting: it is attached to a
     * statement only because every problem needs one, so the code that ran the statement has nothing to do with it.
     */
    public static String placeInCode(ProblemType type, String className, String methodName) {
        return hasOwnStatement(type) ? placeInCode(className, methodName) : null;
    }

    /** Whether the statement of the problem causes it. */
    static boolean hasOwnStatement(ProblemType type) {
        return type != ProblemType.OPEN_SESSION_IN_VIEW && type != ProblemType.DUPLICATE_INDEX;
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
