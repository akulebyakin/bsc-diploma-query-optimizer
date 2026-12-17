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
