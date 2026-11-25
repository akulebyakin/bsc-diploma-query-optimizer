package io.github.akulebyakin.qopt.worker.analysis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Pattern;

/**
 * Statement fingerprints for grouping (US2.1) and the SQL rewriting the analysis needs. Input is the collector's
 * normalized SQL, in which literals are already replaced by {@code ?} (US1.4). The fingerprint text additionally
 * collapses whitespace, lower-cases everything outside double-quoted identifiers and writes every
 * {@code IN (?, ..., ?)} list as {@code in (?)}, so that statements that differ only in list length fall into one group.
 *
 * <p>Placeholders are found by a small lexer that skips double-quoted identifiers, single-quoted strings, comments and
 * the pgjdbc escape {@code ??} (a literal {@code ?} operator).
 */
public final class Fingerprints {

    /** Representative prefix pattern used to plan a prefix-shaped LIKE parameter (planning aid, not a value). */
    public static final String PREFIX_LITERAL = "'a%'";
    /** Hibernate's LIKE escape character, the backslash, used for an {@code ESCAPE ?} placeholder. */
    public static final String ESCAPE_LITERAL = "E'\\\\'";

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern IN_LIST = Pattern.compile("\\bin\\s*+\\(\\s*+\\?(?:\\s*+,\\s*+\\?)*+\\s*+\\)");
    private static final Pattern ESCAPE_BEFORE = Pattern.compile("(?i)\\bescape\\s*$");

    private Fingerprints() {
    }

    /** The fingerprint text of a normalized statement. */
    public static String normalize(String sql) {
        String collapsed = WHITESPACE.matcher(sql.strip()).replaceAll(" ");
        return IN_LIST.matcher(lowerOutsideQuotes(collapsed)).replaceAll("in (?)");
    }

    /** SHA-256 (hex) of the fingerprint text; stored per statement. */
    public static String of(String sql) {
        return sha256(normalize(sql));
    }

    static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /** Number of {@code ?} placeholders. */
    public static int placeholders(String sql) {
        int[] count = {0};
        rewrite(sql, k -> {
            count[0]++;
            return "?";
        });
        return count[0];
    }

    /** Rewrites placeholders as {@code $1..$n} for {@code EXPLAIN (GENERIC_PLAN)}. */
    public static String toPositional(String sql) {
        return toPlanningSql(sql, Map.of());
    }

    /**
     * SQL for planning: the k-th placeholder becomes {@code literals.get(k)} if present, the backslash literal if it
     * follows {@code ESCAPE}, otherwise the next {@code $n} (numbered without gaps, because a generic plan cannot
     * infer the type of an unused parameter). The k-th {@code ?} is the k-th JDBC parameter only up to the first
     * literal that the collector replaced by {@code ?}.
     */
    public static String toPlanningSql(String sql, Map<Integer, String> literals) {
        int[] next = {0};
        StringBuilder out = new StringBuilder();
        return rewrite(sql, out, k -> {
            if (literals.containsKey(k)) {
                return literals.get(k);
            }
            if (ESCAPE_BEFORE.matcher(out).find()) {
                return ESCAPE_LITERAL;
            }
            return "$" + (++next[0]);
        });
    }

    /** True if the statement is a query: after leading comments and parentheses it starts with SELECT or WITH. */
    public static boolean isQuery(String sql) {
        int i = 0;
        int n = sql.length();
        while (i < n) {
            char c = sql.charAt(i);
            if (Character.isWhitespace(c) || c == '(') {
                i++;
            } else if (sql.startsWith("--", i)) {
                int end = sql.indexOf('\n', i);
                i = end < 0 ? n : end + 1;
            } else if (sql.startsWith("/*", i)) {
                int end = sql.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
            } else {
                break;
            }
        }
        String head = sql.substring(i).toLowerCase(Locale.ROOT);
        return head.startsWith("select") || head.startsWith("with");
    }

    private static String rewrite(String sql, IntFunction<String> placeholder) {
        return rewrite(sql, new StringBuilder(sql.length() + 8), placeholder);
    }

    /** Copies {@code sql} into {@code out}, replacing the k-th placeholder (1-based) by {@code placeholder(k)}. */
    private static String rewrite(String sql, StringBuilder out, IntFunction<String> placeholder) {
        int n = sql.length();
        int k = 0;
        int i = 0;
        while (i < n) {
            char c = sql.charAt(i);
            int end;
            if (c == '"' || c == '\'') {
                end = closing(sql, i + 1, c);
            } else if (sql.startsWith("--", i)) {
                int nl = sql.indexOf('\n', i);
                end = nl < 0 ? n : nl;
            } else if (sql.startsWith("/*", i)) {
                int close = sql.indexOf("*/", i + 2);
                end = close < 0 ? n : close + 2;
            } else if (c == '?' && i + 1 < n && sql.charAt(i + 1) == '?') {
                out.append('?'); // pgjdbc escape for a literal ? operator
                i += 2;
                continue;
            } else if (c == '?') {
                out.append(placeholder.apply(++k));
                i++;
                continue;
            } else {
                out.append(c);
                i++;
                continue;
            }
            out.append(sql, i, end);
            i = end;
        }
        return out.toString();
    }

    /** Index after the closing quote (doubled quotes stay inside), or the end of the text. */
    private static int closing(String s, int i, char quote) {
        int n = s.length();
        while (i < n) {
            if (s.charAt(i) == quote) {
                if (i + 1 < n && s.charAt(i + 1) == quote) {
                    i += 2;
                } else {
                    return i + 1;
                }
            } else {
                i++;
            }
        }
        return n;
    }

    private static String lowerOutsideQuotes(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        boolean quoted = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            }
            out.append(quoted ? c : Character.toLowerCase(c));
        }
        return out.toString();
    }
}
