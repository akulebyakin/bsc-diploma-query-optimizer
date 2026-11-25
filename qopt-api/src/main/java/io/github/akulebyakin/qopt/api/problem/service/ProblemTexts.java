package io.github.akulebyakin.qopt.api.problem.service;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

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
        if (type == ProblemType.N_PLUS_ONE) {
            return table == null ? "Repeated queries" : "Repeated queries on " + table;
        }
        return table == null ? "Full table scan" : "Full scan of " + table;
    }

    /**
     * One-line summary: "14 repeated queries per request" (N+1) or "about 100,010 rows read" (full scan); without
     * evidence the long name of the type.
     */
    public static String summary(ProblemType type, Integer repeatMax, Double tableRows) {
        if (type == ProblemType.N_PLUS_ONE) {
            return repeatMax == null ? "Repeated queries (N+1)" : repeatMax + " repeated queries per request";
        }
        return tableRows == null ? "Full table scan"
                : "about " + NumberFormat.getIntegerInstance(Locale.ENGLISH).format(Math.round(tableRows))
                        + " rows read";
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

    static String firstTable(String sql) {
        if (sql == null) {
            return null;
        }
        Matcher matcher = FROM_TABLE.matcher(sql);
        return matcher.find() ? matcher.group(1) : null;
    }
}
