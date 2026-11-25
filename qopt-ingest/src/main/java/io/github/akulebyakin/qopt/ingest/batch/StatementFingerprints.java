package io.github.akulebyakin.qopt.ingest.batch;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Fingerprint of a normalized statement (US2.1), computed when the statement is stored, so that an analysis never
 * sees a statement without one. A copy of {@code Fingerprints.normalize} and {@code Fingerprints.of} of the analysis
 * (qopt-platform until step B5 moves it to qopt-worker): the ingest service must not depend on the analysis code,
 * but both must compute the same text, otherwise statements stored by ingest and statements grouped by the analysis
 * would fall into different groups. {@code IngestFingerprintTest} in qopt-platform checks that they agree.
 *
 * <p>The fingerprint text collapses whitespace, lower-cases everything outside double-quoted identifiers and writes
 * every {@code IN (?, ..., ?)} list as {@code in (?)}.
 */
public final class StatementFingerprints {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern IN_LIST = Pattern.compile("\\bin\\s*+\\(\\s*+\\?(?:\\s*+,\\s*+\\?)*+\\s*+\\)");

    private StatementFingerprints() {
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

    /** SHA-256 of the UTF-8 bytes, as lower-case hex. */
    static String sha256(String text) {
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
