package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small text tests on normalized SQL that the checks share. They look at the statement's shape only (keywords and the
 * first table), never at values, which the collector does not send.
 */
public final class SqlShapes {

    private static final Pattern WRITE = Pattern.compile(
            "^\\s*(insert\\s+into|update|delete\\s+from)\\s+(\"?[\\w$]+\"?(?:\\.\"?[\\w$]+\"?)?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FROM = Pattern.compile("\\bfrom\\s+(\"?[\\w$]+\"?(?:\\.\"?[\\w$]+\"?)?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PAGED = Pattern.compile("\\b(limit|offset|fetch\\s+(first|next))\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern COUNT = Pattern.compile("^\\s*select\\s+count\\s*\\(", Pattern.CASE_INSENSITIVE);
    private static final Pattern NEXTVAL = Pattern.compile("^\\s*select\\s+nextval\\s*\\(", Pattern.CASE_INSENSITIVE);

    private static final Pattern DERIVED = Pattern.compile("^\\s*select\\s+count\\s*\\([^()]*\\)[^()]*\\bfrom\\s*\\(",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FROM_START = Pattern.compile("from\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WHERE_START = Pattern.compile("where\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WHERE_END = Pattern.compile(
            "(group\\s+by|having|window|order\\s+by|limit|offset|fetch|for|union|intersect|except)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ID_LIST = Pattern.compile(
            "(^|[\\s(])\"?(\\w+_)?id\"?(\\s*in\\((?!select)|=any\\()");

    private SqlShapes() {
    }

    /** The kind of a write ({@code INSERT}, {@code UPDATE}, {@code DELETE}), empty for any other statement. */
    public static Optional<String> writeKind(String sql) {
        Matcher m = WRITE.matcher(sql);
        return m.find() ? Optional.of(m.group(1).split("\\s+")[0].toUpperCase(Locale.ROOT)) : Optional.empty();
    }

    /** Table written by an INSERT, UPDATE or DELETE, without quotes; empty for any other statement. */
    public static Optional<String> writtenTable(String sql) {
        Matcher m = WRITE.matcher(sql);
        return m.find() ? Optional.of(unquote(m.group(2))) : Optional.empty();
    }

    /** First table after {@code FROM}, without quotes and schema. */
    public static Optional<String> firstTable(String sql) {
        Matcher m = FROM.matcher(sql);
        return m.find() ? Optional.of(bareName(unquote(m.group(1)))) : Optional.empty();
    }

    /** True if the statement names {@code table} (without schema) after FROM, JOIN, INTO or UPDATE. */
    public static boolean mentionsTable(String sql, String table) {
        String quoted = Pattern.quote(table);
        return Pattern.compile("\\b(from|join|into|update)\\s+(\"?[\\w$]+\"?\\.)?\"?" + quoted + "\"?(\\s|$|,|\\))",
                Pattern.CASE_INSENSITIVE).matcher(sql).find();
    }

    /**
     * The outermost {@code WHERE} condition without aliases, in lower case and with single spaces, so that the same
     * filter of two statements compares equal; empty text without a filter.
     */
    public static String filter(String sql) {
        int start = topLevel(sql, 0, WHERE_START);
        if (start < 0) {
            Matcher derived = DERIVED.matcher(sql); // select count(*) from (select distinct ... where ...) q
            return derived.find() ? filter(sql.substring(derived.end(), Math.max(derived.end(), sql.lastIndexOf(')'))))
                    : "";
        }
        int from = start + "where".length();
        int end = topLevel(sql, from, WHERE_END);
        return sql.substring(from, end < 0 ? sql.length() : end).toLowerCase(Locale.ROOT)
                .replaceAll("\"?[\\w$]+\"?\\.", "").replaceAll("\\s+", " ").replaceAll(" ?([(),=<>]) ?", "$1").strip();
    }

    /** True if the outermost filter lists ids: {@code id in (...)}, {@code owner_id = any (?)}. */
    public static boolean filteredByIds(String sql) {
        return ID_LIST.matcher(filter(sql)).find();
    }

    /** Start of the first match of {@code keyword} outside parentheses and quotes, or -1. */
    private static int topLevel(String sql, int from, Pattern keyword) {
        Matcher m = keyword.matcher(sql);
        int depth = 0;
        char quote = 0;
        for (int i = from; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (quote != 0) {
                quote = c == quote ? 0 : quote;
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            } else if (depth == 0 && (i == 0 || !Character.isJavaIdentifierPart(sql.charAt(i - 1)))
                    && m.region(i, sql.length()).lookingAt()) {
                return i;
            }
        }
        return -1;
    }

    /**
     * True if the statement joins {@code table} (without schema) and selects columns of it, as a fetch does; a join
     * that only filters does not load the table's rows.
     */
    public static boolean fetchesTable(String sql, String table) {
        int from = topLevel(sql, 0, FROM_START);
        if (from < 0) {
            return false;
        }
        String columns = sql.substring(0, from);
        Matcher join = Pattern.compile("\\bjoin\\s+(?:\"?[\\w$]+\"?\\.)?\"?" + Pattern.quote(table)
                + "\"?\\s+(?:as\\s+)?\"?([\\w$]+)", Pattern.CASE_INSENSITIVE).matcher(sql);
        while (join.find()) {
            String alias = "on".equalsIgnoreCase(join.group(1)) ? table : join.group(1);
            if (Pattern.compile("(^|[\\s,(])\"?" + Pattern.quote(alias) + "\"?\\.", Pattern.CASE_INSENSITIVE)
                    .matcher(columns).find()) {
                return true;
            }
        }
        return false;
    }

    /** True if the statement limits its rows: {@code LIMIT}, {@code OFFSET} or {@code FETCH FIRST/NEXT}. */
    public static boolean paged(String sql) {
        return PAGED.matcher(sql).find();
    }

    /** True for {@code select count(...)}. */
    public static boolean count(String sql) {
        return COUNT.matcher(sql).find();
    }

    /** True for {@code select nextval(...)}, the way Hibernate reads a sequence on PostgreSQL. */
    public static boolean nextval(String sql) {
        return NEXTVAL.matcher(sql).find();
    }

    /** The statement cut to {@code max} characters for a fact, with an ellipsis when cut. */
    public static String shorten(String sql, int max) {
        String flat = sql.replaceAll("\\s+", " ").trim();
        return flat.length() <= max ? flat : flat.substring(0, max - 1) + "…";
    }

    static String unquote(String name) {
        return name.replace("\"", "");
    }

    static String bareName(String qualified) {
        int dot = qualified.lastIndexOf('.');
        return dot < 0 ? qualified : qualified.substring(dot + 1);
    }
}
