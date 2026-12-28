package io.github.akulebyakin.qopt.migrate;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * V50 (ADR 0105): held connections were one problem per statement and are one per endpoint. One of the older problems
 * of an endpoint continues under the new key, an open one before a marked one. Needs Docker.
 */
class HeldConnectionKeyMigrationIT extends AbstractMigratedDatabaseIT {

    /** What {@code Problem.key()} of qopt-worker hashes for {@code POST /orders}: a change there needs a migration. */
    private static final String HASHED = "HELD_CONNECTION\n\u0001connection\nPOST /orders";

    @Test
    void oneProblemOfAnEndpointKeepsItsHistoryUnderTheNewKey() throws NoSuchAlgorithmException {
        String expected = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(HASHED.getBytes(StandardCharsets.UTF_8)));
        String url = createPlatformDatabase("qopt_v50_from_v49");
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .target("49").load().migrate();
        JdbcTemplate db = adminJdbcFor(url);
        db.update("INSERT INTO project (name, token_sha256, token_hint) VALUES ('petclinic', decode(repeat('ab', 32),"
                + " 'hex'), 'abab')");
        db.update("INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)"
                + " SELECT id, repeat('f', 64), 'select 1' FROM project");
        db.update("INSERT INTO endpoint (project_id, name) SELECT id, n FROM project,"
                + " unnest(array['POST /orders', 'GET /owners']) n");
        problem(db, 'a', "HELD_CONNECTION", "POST /orders", 5);
        problem(db, 'b', "HELD_CONNECTION", "POST /orders", 9);
        problem(db, 'c', "HELD_CONNECTION", "POST /orders", 1);
        problem(db, 'd', "HELD_CONNECTION", "GET /owners", 5);
        problem(db, 'e', "N_PLUS_ONE", "POST /orders", 1);
        db.update("UPDATE problem SET status = 'WONT_FIX', wont_fix_at = now(), wont_fix_reason = 'on purpose'"
                + " WHERE problem_key = repeat('c', 64)");

        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .load().migrate();

        assertThat(db.queryForList("SELECT left(problem_key, 1) FROM problem ORDER BY id", String.class))
                .as("the open problem found last").startsWith(expected.substring(0, 1), "b", "c").endsWith("e");
        assertThat(db.queryForObject("SELECT problem_key FROM problem ORDER BY id LIMIT 1", String.class))
                .isEqualTo(expected);
        assertThat(db.queryForObject("SELECT problem_key = repeat('d', 64) FROM problem p JOIN endpoint e"
                + " ON e.id = p.endpoint_id WHERE e.name = 'GET /owners'", Boolean.class)).isFalse();
    }

    private static void problem(JdbcTemplate db, char key, String type, String endpoint, int daysAgo) {
        db.update("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id, endpoint_id, first_detected_at,
                                     last_detected_at)
                SELECT e.project_id, repeat(?, 64), ?, f.id, e.id, now() - interval '10 days',
                       now() - make_interval(days => ?)
                FROM endpoint e JOIN query_fingerprint f ON f.project_id = e.project_id WHERE e.name = ?""",
                String.valueOf(key), type, daysAgo, endpoint);
    }
}
