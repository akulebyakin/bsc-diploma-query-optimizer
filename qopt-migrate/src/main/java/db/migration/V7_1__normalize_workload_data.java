package db.migration;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Third normal form for the collected workload, step 2 of 3 (GitHub issue #45; plan in V7__normalize_workload.sql).
 * Fills {@code query_fingerprint} and {@code statement_text} from the distinct SQL texts of {@code statement_event}
 * and links every statement to its text. This step is Java because the fingerprint text comes from
 * {@link #fingerprintText}, which SQL cannot compute; the hash in {@code query_fingerprint.fingerprint} is
 * computed the same way as the one ingest stored. Rows that V4 left without a fingerprint
 * are covered too, because every fingerprint is recomputed from the SQL text. The final UPDATE is one set-based
 * statement. On an empty database nothing happens.
 * <p>
 * {@link #fingerprintText} is a frozen copy of {@code Fingerprints.normalize} of {@code qopt-platform} as it was when
 * this migration was applied, so that the migration module does not depend on application code and later changes to
 * the analysis cannot change what this migration computes. {@code V7_1FingerprintTest} checks that it still agrees
 * with the shared {@code StatementFingerprint} of {@code qopt-service-commons}, which the services use since step B11.
 */
public class V7_1__normalize_workload_data extends BaseJavaMigration {

    private static final int BATCH = 500;
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern IN_LIST = Pattern.compile("\\bin\\s*\\(\\s*\\?(?:\\s*,\\s*\\?)*\\s*\\)");

    private record Text(long projectId, String sql, Timestamp firstSeen) {
    }

    @Override
    public void migrate(Context context) throws Exception {
        Connection c = context.getConnection();
        List<Text> texts = new ArrayList<>();
        try (Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("""
                     SELECT project_id, normalized_sql, min(started_at) FROM statement_event
                     GROUP BY project_id, normalized_sql ORDER BY project_id, normalized_sql""")) {
            while (rs.next()) {
                texts.add(new Text(rs.getLong(1), rs.getString(2), rs.getTimestamp(3)));
            }
        }
        try (PreparedStatement fingerprint = c.prepareStatement("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql, first_seen_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (project_id, fingerprint)
                DO UPDATE SET first_seen_at = least(query_fingerprint.first_seen_at, EXCLUDED.first_seen_at)""");
             PreparedStatement text = c.prepareStatement("""
                     INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                     SELECT ?, ?, ?, id FROM query_fingerprint WHERE project_id = ? AND fingerprint = ?""")) {
            int pending = 0;
            for (Text t : texts) {
                String fingerprintSql = fingerprintText(t.sql());
                fingerprint.setLong(1, t.projectId());
                fingerprint.setString(2, sha256(fingerprintSql));
                fingerprint.setString(3, fingerprintSql);
                fingerprint.setTimestamp(4, t.firstSeen());
                fingerprint.addBatch();
                if (++pending == BATCH) {
                    fingerprint.executeBatch();
                    pending = 0;
                }
            }
            fingerprint.executeBatch();
            pending = 0;
            for (Text t : texts) {
                text.setLong(1, t.projectId());
                text.setString(2, sha256(t.sql()));
                text.setString(3, t.sql());
                text.setLong(4, t.projectId());
                text.setString(5, sha256(fingerprintText(t.sql())));
                text.addBatch();
                if (++pending == BATCH) {
                    text.executeBatch();
                    pending = 0;
                }
            }
            text.executeBatch();
        }
        try (Statement s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE statement_event e SET statement_text_id = t.id
                    FROM statement_text t
                    WHERE t.project_id = e.project_id AND t.normalized_sql = e.normalized_sql""");
        }
    }

    static String sha256(String text) throws NoSuchAlgorithmException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }

    /**
     * Fingerprint text of a normalized statement: whitespace collapsed, lower case outside double-quoted identifiers,
     * every {@code IN (?, ..., ?)} list written as {@code in (?)}.
     */
    static String fingerprintText(String sql) {
        String collapsed = WHITESPACE.matcher(sql.strip()).replaceAll(" ");
        return IN_LIST.matcher(lowerOutsideQuotes(collapsed)).replaceAll("in (?)");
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
