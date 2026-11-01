package io.github.akulebyakin.qopt.platform.analysis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Statement fingerprints for grouping (US2.1). Input is the collector's normalized SQL, in which literals are already
 * replaced by {@code ?} (US1.4). The fingerprint text additionally collapses whitespace, lower-cases everything outside
 * double-quoted identifiers and writes every {@code IN (?, ..., ?)} list as {@code in (?)}, so that statements that
 * differ only in list length fall into one group.
 */
public final class Fingerprints {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern IN_LIST = Pattern.compile("\\bin\\s*\\(\\s*\\?(?:\\s*,\\s*\\?)*\\s*\\)");

    private Fingerprints() {
    }

    /** The fingerprint text of a normalized statement. */
    public static String normalize(String sql) {
        String collapsed = WHITESPACE.matcher(sql.strip()).replaceAll(" ");
        return IN_LIST.matcher(lowerOutsideQuotes(collapsed)).replaceAll("in (?)");
    }

    /** SHA-256 (hex) of the fingerprint text; stored per statement. */
    public static String of(String sql) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalize(sql).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /** Number of {@code ?} placeholders outside double-quoted identifiers. */
    public static int placeholders(String sql) {
        int count = 0;
        boolean quoted = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            } else if (c == '?' && !quoted) {
                count++;
            }
        }
        return count;
    }

    /**
     * Rewrites {@code ?} placeholders as {@code $1..$n} for {@code EXPLAIN (GENERIC_PLAN)}. The k-th {@code ?} becomes
     * {@code $k}; it is the k-th JDBC parameter only up to the first literal that the collector replaced by {@code ?}.
     */
    public static String toPositional(String sql) {
        StringBuilder out = new StringBuilder(sql.length() + 8);
        int n = 0;
        boolean quoted = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            }
            if (c == '?' && !quoted) {
                out.append('$').append(++n);
            } else {
                out.append(c);
            }
        }
        return out.toString();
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
