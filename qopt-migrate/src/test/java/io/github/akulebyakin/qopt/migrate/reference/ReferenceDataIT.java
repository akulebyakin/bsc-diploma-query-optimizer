package io.github.akulebyakin.qopt.migrate.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

/**
 * Reference tables of V5 and their rows from {@code R__reference_data.sql} (GitHub issue #43; status {@code CANCELLED}
 * of V17). Needs Docker.
 */
class ReferenceDataIT extends AbstractMigratedDatabaseIT {

    static Stream<Arguments> enumsAndTables() {
        return Stream.of(
                Arguments.of(PlatformRole.class, "role"),
                Arguments.of(ProblemType.class, "problem_type"),
                Arguments.of(ProblemStatus.class, "problem_status"),
                Arguments.of(RecommendationKind.class, "recommendation_kind"),
                Arguments.of(RecommendationStatus.class, "recommendation_status"),
                Arguments.of(VerificationStatus.class, "verification_status"),
                Arguments.of(VerdictCode.class, "verdict"));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("enumsAndTables")
    void javaEnumAndReferenceTableHaveTheSameCodes(Class<? extends Enum<?>> codes, String table) {
        List<String> rows = apiJdbc.queryForList("SELECT code FROM " + table, String.class);
        List<String> constants = Arrays.stream(codes.getEnumConstants()).map(Enum::name).toList();
        assertThat(rows).containsExactlyInAnyOrderElementsOf(constants);
    }

    @Test
    void referenceTablesHoldExactlyTheDocumentedRows() {
        assertThat(count("role")).isEqualTo(4);
        assertThat(count("problem_type")).isEqualTo(14);
        assertThat(count("problem_status")).isEqualTo(2);
        assertThat(count("recommendation_kind")).isEqualTo(4);
        assertThat(count("recommendation_status")).isEqualTo(4);
        assertThat(count("recommendation_status_transition")).isEqualTo(6);
        assertThat(count("verification_status")).isEqualTo(6);
        assertThat(apiJdbc.queryForList("SELECT code FROM verification_status WHERE is_active", String.class))
                .containsExactlyInAnyOrder("QUEUED", "RUNNING");
        assertThat(count("verdict")).isEqualTo(4);
        assertThat(apiJdbc.queryForMap("SELECT name, is_final FROM recommendation_status WHERE code = 'ACCEPTED'"))
                .containsEntry("name", "Accepted").containsEntry("is_final", true);
        assertThat(apiJdbc.queryForList("SELECT from_status || '>' || to_status FROM recommendation_status_transition",
                String.class)).containsExactlyInAnyOrder("UNVERIFIED>VERIFIED", "UNVERIFIED>REJECTED",
                "VERIFIED>ACCEPTED", "VERIFIED>REJECTED", "ACCEPTED>VERIFIED", "REJECTED>UNVERIFIED");
    }

    @Test
    void unknownProblemTypeIsRejectedByTheForeignKey() {
        String token = insertProject("petclinic");
        long projectId = apiJdbc.queryForObject("SELECT id FROM project", Long.class);
        // the fingerprint as qopt-ingest stores it, the problem as the analysis of qopt-worker would
        long fingerprintId = ingestJdbc.queryForObject("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
                VALUES (?, repeat('f', 64), 'select 1') RETURNING id""", Long.class, projectId);
        assertThatThrownBy(() -> workerJdbc.update("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id)
                VALUES (?, repeat('a', 64), 'UNKNOWN', ?)""", projectId, fingerprintId))
                .rootCause().isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("23503");
        assertThat(token).isNotBlank();
    }

    @Test
    void noServiceCanChangeReferenceData() {
        for (JdbcTemplate service : List.of(apiJdbc, ingestJdbc, workerJdbc)) {
            assertThatThrownBy(() -> service.update("UPDATE verdict SET name = 'x' WHERE code = 'NEUTRAL'"))
                    .rootCause().isInstanceOf(SQLException.class)
                    .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("42501");
        }
    }

    @Test
    void databaseAtV4WithDataMigratesAndKeepsAllRows() {
        String url = createPlatformDatabase("qopt_from_v4");
        // the database as it was before V5: versioned migrations up to 4.1 only (Flyway would otherwise also apply
        // the repeatable migration, which did not exist then)
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .target("4.1").repeatableSqlMigrationPrefix("NONE_").load().migrate();
        JdbcTemplate db = new JdbcTemplate(new SimpleDriverDataSource(new org.postgresql.Driver(), url,
                DB_ADMIN_USER, DB_ADMIN_PASSWORD));
        db.update("INSERT INTO project (name, token_sha256) VALUES ('old', decode(repeat('ab', 32), 'hex'))");
        long projectId = db.queryForObject("SELECT id FROM project", Long.class);
        long runId = insertRun(db, projectId);
        long n1 = insertProblem(db, projectId, runId, "N_PLUS_ONE", "a");
        long fs = insertProblem(db, projectId, runId, "FULL_SCAN", "b");
        db.update("UPDATE problem SET status = 'NOT_DETECTED' WHERE id = ?", fs);
        db.update("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, before_sql,
                                            child_table, fk_column, after_sql_note)
                VALUES (?, ?, repeat('c', 64), 'N_PLUS_ONE_FIX', 'batch fetch', 'select 1', 'visits', 'pet_id',
                        'no IN after-variant')""", projectId, n1);

        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .load().migrate();

        assertThat(db.queryForList("SELECT type || ':' || status FROM problem ORDER BY id", String.class))
                .containsExactly("N_PLUS_ONE:OPEN", "FULL_SCAN:NOT_DETECTED");
        assertThat(db.queryForObject("SELECT kind || ':' || status FROM recommendation", String.class))
                .isEqualTo("N_PLUS_ONE_FIX:UNVERIFIED");
        // placeholders of V5 replaced by the real texts of R__reference_data.sql
        Map<String, Object> type = db.queryForMap("SELECT name, description FROM problem_type WHERE code = 'N_PLUS_ONE'");
        assertThat(type).containsEntry("name", "N+1 queries");
        assertThat(db.queryForObject("SELECT count(*) FROM problem_status WHERE description LIKE 'placeholder%'",
                Integer.class)).isZero();
        // CREATE_INDEX, N_PLUS_ONE_FIX, QUERY_REWRITE and BATCH_WRITE (V30, ADR 0066)
        assertThat(db.queryForObject("SELECT count(*) FROM recommendation_kind", Integer.class)).isEqualTo(4);
    }

    private static long insertRun(JdbcTemplate db, long projectId) {
        return db.queryForObject("""
                INSERT INTO analysis_run (project_id, started_at, finished_at, statements, requests,
                    n_plus_one_threshold, full_scan_row_threshold, full_scan_status, plans_explained, plans_failed)
                VALUES (?, now(), now(), 0, 0, 10, 10000, 'SKIPPED', 0, 0) RETURNING id""", Long.class, projectId);
    }

    /** Problem in the V4 form (before V8 moved its metrics to problem_detection). */
    private static long insertProblem(JdbcTemplate db, long projectId, long runId, String type, String keyChar) {
        return db.queryForObject("""
                INSERT INTO problem (project_id, problem_key, analysis_run_id, type, fingerprint, statement_sql,
                    calls, total_duration_ns, share_of_endpoint_time)
                VALUES (?, repeat(?, 64), ?, ?, repeat('f', 64), 'select 1', 1, 1, 0.5) RETURNING id""",
                Long.class, projectId, keyChar, runId, type);
    }
}
