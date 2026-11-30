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
 * V20 (defect E2E-6, ADR 0034) on a database at V19 that holds the same index proposed for three problems: one
 * survivor per project and DDL (a decided copy first), the other copies point to it and their problems become links;
 * the survivor and every single index recommendation get the key without the problem key; other kinds are untouched.
 * Needs Docker.
 */
class IndexRecommendationMergeMigrationIT extends AbstractMigratedDatabaseIT {

    private static final String VISITS_DDL = "CREATE INDEX \"qopt_visits_pet_id_idx\" ON \"public\".\"visits\" (\"pet_id\")";
    private static final String OWNERS_DDL =
            "CREATE INDEX \"qopt_owners_last_name_pattern_idx\" ON \"public\".\"owners\" (\"last_name\" text_pattern_ops)";

    @Test
    void copiesOfOneIndexAreMergedIntoTheDecidedOne() {
        String url = createPlatformDatabase("qopt_v20_from_v19");
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .target("19").load().migrate();
        JdbcTemplate db = adminJdbcFor(url);
        db.update("INSERT INTO project (name, token_sha256, token_hint) VALUES ('petclinic', decode(repeat('ab', 32),"
                + " 'hex'), 'abab')");
        long project = db.queryForObject("SELECT id FROM project", Long.class);
        long fingerprint = db.queryForObject("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
                VALUES (?, repeat('f', 64), 'select * from visits v1_0 where v1_0.pet_id = ?') RETURNING id""",
                Long.class, project);
        long p1 = problem(db, project, fingerprint, 'a', "FULL_SCAN");
        long p2 = problem(db, project, fingerprint, 'b', "FULL_SCAN");
        long p3 = problem(db, project, fingerprint, 'c', "FULL_SCAN");
        long p4 = problem(db, project, fingerprint, 'd', "FULL_SCAN");
        long p5 = problem(db, project, fingerprint, 'e', "N_PLUS_ONE");
        long oldest = index(db, project, p1, '1', VISITS_DDL);
        long accepted = index(db, project, p2, '2', VISITS_DDL);
        long third = index(db, project, p3, '3', VISITS_DDL);
        long single = index(db, project, p4, '4', OWNERS_DDL);
        long nPlusOne = db.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, before_sql)
                VALUES (?, ?, repeat('5', 64), 'N_PLUS_ONE_FIX', 'N+1 on visits', 'select 1') RETURNING id""",
                Long.class, project, p5);
        // a decision without the verification the status trigger asks for: only the merge rule is under test here
        db.execute("ALTER TABLE recommendation DISABLE TRIGGER recommendation_status_check");
        db.update("UPDATE recommendation SET status = 'ACCEPTED' WHERE id = ?", accepted);
        db.execute("ALTER TABLE recommendation ENABLE TRIGGER recommendation_status_check");

        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .load().migrate();

        assertThat(mergedInto(db, oldest)).isEqualTo(accepted);
        assertThat(mergedInto(db, third)).isEqualTo(accepted);
        assertThat(mergedInto(db, accepted)).isNull();
        assertThat(mergedInto(db, single)).isNull();
        assertThat(mergedInto(db, nPlusOne)).isNull();
        assertThat(db.queryForList("SELECT problem_id FROM recommendation_problem WHERE recommendation_id = ?"
                + " ORDER BY problem_id", Long.class, accepted)).containsExactly(p1, p3);
        assertThat(db.queryForObject("SELECT count(*) FROM recommendation_problem", Integer.class)).isEqualTo(2);
        assertThat(key(db, accepted)).isEqualTo(sha256("CREATE_INDEX\n" + VISITS_DDL));
        assertThat(key(db, single)).isEqualTo(sha256("CREATE_INDEX\n" + OWNERS_DDL));
        assertThat(key(db, oldest)).isEqualTo("1".repeat(64));
        assertThat(key(db, nPlusOne)).isEqualTo("5".repeat(64));
        // status history and status of the merged copies are kept as they were
        assertThat(db.queryForObject("SELECT status FROM recommendation WHERE id = ?", String.class, oldest))
                .isEqualTo("UNVERIFIED");
        assertThat(db.queryForObject("SELECT merged_into_id FROM v_recommendation_overview WHERE recommendation_id = ?",
                Long.class, third)).isEqualTo(accepted);
        assertThat(db.queryForObject("SELECT to_regclass('public.v20_groups')", String.class)).isNull();
    }

    @Test
    void withoutADecisionTheVerifiedThenTheOldestCopySurvives() {
        String url = createPlatformDatabase("qopt_v20_verified");
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .target("19").load().migrate();
        JdbcTemplate db = adminJdbcFor(url);
        db.update("INSERT INTO project (name, token_sha256, token_hint) VALUES ('petclinic', decode(repeat('cd', 32),"
                + " 'hex'), 'cdcd')");
        long project = db.queryForObject("SELECT id FROM project", Long.class);
        long fingerprint = db.queryForObject("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
                VALUES (?, repeat('f', 64), 'select 1') RETURNING id""", Long.class, project);
        long a = index(db, project, problem(db, project, fingerprint, 'a', "FULL_SCAN"), '1', VISITS_DDL);
        long b = index(db, project, problem(db, project, fingerprint, 'b', "FULL_SCAN"), '2', VISITS_DDL);
        long c = index(db, project, problem(db, project, fingerprint, 'c', "FULL_SCAN"), '3', OWNERS_DDL);
        long d = index(db, project, problem(db, project, fingerprint, 'd', "FULL_SCAN"), '4', OWNERS_DDL);
        db.execute("ALTER TABLE recommendation DISABLE TRIGGER recommendation_status_check");
        db.update("UPDATE recommendation SET status = 'VERIFIED' WHERE id = ?", b);
        db.execute("ALTER TABLE recommendation ENABLE TRIGGER recommendation_status_check");

        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .load().migrate();

        assertThat(mergedInto(db, a)).isEqualTo(b);
        assertThat(mergedInto(db, d)).isEqualTo(c);
        assertThat(mergedInto(db, b)).isNull();
        assertThat(mergedInto(db, c)).isNull();
    }

    private static long problem(JdbcTemplate db, long project, long fingerprint, char key, String type) {
        return db.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id)
                VALUES (?, repeat(?, 64), ?, ?) RETURNING id""", Long.class, project, String.valueOf(key), type,
                fingerprint);
    }

    private static long index(JdbcTemplate db, long project, long problem, char key, String ddl) {
        long id = db.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, before_sql)
                VALUES (?, ?, repeat(?, 64), 'CREATE_INDEX', 'Sequential scan', 'select 1') RETURNING id""",
                Long.class, project, problem, String.valueOf(key));
        db.update("""
                INSERT INTO index_recommendation (recommendation_id, table_schema, table_name, index_ddl)
                VALUES (?, 'public', 'visits', ?)""", id, ddl);
        return id;
    }

    private static Long mergedInto(JdbcTemplate db, long recommendation) {
        return db.queryForObject("SELECT merged_into_id FROM recommendation WHERE id = ?", Long.class, recommendation);
    }

    private static String key(JdbcTemplate db, long recommendation) {
        return db.queryForObject("SELECT recommendation_key FROM recommendation WHERE id = ?", String.class,
                recommendation);
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
