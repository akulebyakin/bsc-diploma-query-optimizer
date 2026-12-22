package io.github.akulebyakin.qopt.commons.workload;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Fingerprint of a normalized statement (US2.1), part of the data contract between the services: qopt-ingest stores
 * it with every statement and the analysis of qopt-worker groups statements by it, so both must compute exactly the
 * same value. Before step B11 each service had its own copy of this logic; now both call this class. The migration
 * {@code V7_1__normalize_workload_data} keeps its own frozen copy (ADR 0028), which {@code V7_1FingerprintTest}
 * compares with this class.
 *
 * <p>Input is the collector's normalized SQL, in which literals are already replaced by {@code ?} (US1.4). The
 * fingerprint text collapses whitespace, lower-cases everything outside double-quoted identifiers and writes every
 * {@code IN (?, ..., ?)} list as {@code in (?)}, so that statements that differ only in list length fall into one
 * group. Row counts and the constant of {@code EXISTS (SELECT 1}, which the collector keeps since ADR 0071, are written
 * as {@code ?} again: pages of different size are one statement, and texts stored before stay in their group. The
 * fingerprint is the SHA-256 (lower-case hex) of that text.
 */
public final class StatementFingerprint {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    // possessive quantifiers: a list of 50,000 placeholders must not recurse once per element (Sonar rule S5998)
    private static final Pattern IN_LIST = Pattern.compile("\\bin\\s*+\\(\\s*+\\?(?:\\s*+,\\s*+\\?)*+\\s*+\\)");

    private static final Pattern ROW_COUNT = Pattern.compile("(?<![\\w$.\"])(limit|offset|fetch first|fetch next) \\d++");
    private static final Pattern EXISTS_ONE = Pattern.compile("(?<![\\w$.\"])(exists ?\\( ?select) 1\\b");

    private StatementFingerprint() {
    }

    /** The fingerprint text of a normalized statement. */
    public static String normalize(String sql) {
        String collapsed = WHITESPACE.matcher(sql.strip()).replaceAll(" ");
        String lists = IN_LIST.matcher(lowerOutsideQuotes(collapsed)).replaceAll("in (?)");
        return EXISTS_ONE.matcher(ROW_COUNT.matcher(lists).replaceAll("$1 ?")).replaceAll("$1 ?");
    }

    /** SHA-256 (hex) of the fingerprint text; stored per statement. */
    public static String of(String sql) {
        return sha256(normalize(sql));
    }

    /** SHA-256 of the UTF-8 bytes, as lower-case hex. */
    public static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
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
