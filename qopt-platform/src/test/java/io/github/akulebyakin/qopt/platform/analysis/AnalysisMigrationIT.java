package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.worker.analysis.Fingerprints;
import io.github.akulebyakin.qopt.worker.analysis.Problem;
import io.github.akulebyakin.qopt.worker.analysis.Recommendation;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

/**
 * Normalized analysis results (V8, GitHub issue #46): a database at 7.2 with problems and recommendations in the
 * wide V4 form migrates, keeps every problem and recommendation id (verifications will reference them) and reads
 * back the same values through the repository. Needs Docker.
 */
class AnalysisMigrationIT extends AbstractPostgresIT {

    private static final String PETS_SQL = "select p1_0.owner_id from pets p1_0 where p1_0.owner_id=?";
    private static final String VISITS_SQL = "select v1_0.pet_id from visits v1_0 where v1_0.pet_id=?";
    private static final String OWNERS_SQL = "select o1_0.id from owners o1_0 where o1_0.last_name like ? escape ?";

    @Test
    void databaseAt72MigratesAndKeepsProblemAndRecommendationIds() {
        String url = createPlatformDatabase("qopt_from_v72");
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .target("7.2").load().migrate();
        JdbcTemplate db = new JdbcTemplate(new SimpleDriverDataSource(new org.postgresql.Driver(), url,
                DB_ADMIN_USER, DB_ADMIN_PASSWORD));
        db.update("INSERT INTO project (name, token_sha256) VALUES ('petclinic', decode(repeat('ab', 32), 'hex'))");
        long project = db.queryForObject("SELECT id FROM project", Long.class);
        for (String sql : List.of(PETS_SQL, VISITS_SQL, OWNERS_SQL)) {
            long fp = db.queryForObject("""
                    INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql) VALUES (?, ?, ?)
                    RETURNING id""", Long.class, project, Fingerprints.of(sql), Fingerprints.normalize(sql));
            db.update("""
                    INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                    VALUES (?, encode(sha256(convert_to(?, 'UTF8')), 'hex'), ?, ?)""", project, sql, sql, fp);
        }
        long run = db.queryForObject("""
                INSERT INTO analysis_run (project_id, started_at, finished_at, statements, requests,
                    n_plus_one_threshold, full_scan_row_threshold, full_scan_status, plans_explained, plans_failed)
                VALUES (?, now() - interval '1 minute', now(), 65, 3, 10, 10000, 'DONE', 3, 0) RETURNING id""",
                Long.class, project);
        // ids not starting at 1, to show they are kept and not renumbered
        db.execute("SELECT setval(pg_get_serial_sequence('problem', 'id'), 40)");
        db.execute("SELECT setval(pg_get_serial_sequence('recommendation', 'id'), 70)");
        long nPlusOne = db.queryForObject("""
                INSERT INTO problem (project_id, problem_key, analysis_run_id, type, status, endpoint, fingerprint,
                    statement_sql, calls, total_duration_ns, share_of_endpoint_time, location_class, location_method,
                    location_line, parent_sql, repeat_max, repeat_median, affected_requests)
                VALUES (?, repeat('1', 64), ?, 'N_PLUS_ONE', 'OPEN', 'GET /owners', ?, ?, 31, 2480000, 0.62,
                    'org.example.OwnerController', 'processFindForm', 112, ?, 17, 15.5, 2) RETURNING id""",
                Long.class, project, run, Fingerprints.of(VISITS_SQL), VISITS_SQL, PETS_SQL);
        long fullScan = db.queryForObject("""
                INSERT INTO problem (project_id, problem_key, analysis_run_id, type, status, endpoint, fingerprint,
                    statement_sql, calls, total_duration_ns, share_of_endpoint_time, table_schema, table_name,
                    table_rows, plan_rows, scan_filter)
                VALUES (?, repeat('2', 64), ?, 'FULL_SCAN', 'NOT_DETECTED', 'GET /owners', ?, ?, 2, 900000, 0.2,
                    'public', 'owners', 20000, 1, '(last_name ~~ ''a%'')') RETURNING id""",
                Long.class, project, run, Fingerprints.of(OWNERS_SQL), OWNERS_SQL);
        long index = db.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, index_ddl,
                    before_sql)
                VALUES (?, ?, repeat('3', 64), 'CREATE_INDEX', 'Index owners.last_name', ?, ?) RETURNING id""",
                Long.class, project, fullScan,
                "CREATE INDEX \"qopt_owners_last_name_pattern_idx\" ON \"public\".\"owners\" (\"last_name\")",
                OWNERS_SQL);
        long fix = db.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, index_ddl,
                    before_sql, after_sql_template, parent_sql, child_table, fk_column, parent_table, association,
                    batch_size, orm_changes)
                VALUES (?, ?, repeat('4', 64), 'N_PLUS_ONE_FIX', 'Batch fetch visits', NULL, ?,
                    'select v1_0.pet_id from visits v1_0 where v1_0.pet_id in ({ids})', ?, 'visits', 'pet_id',
                    'pets', 'pets.visits', 32,
                    '[{"type": "BATCH_SIZE", "target": "pets.visits", "snippet": "@BatchSize(size = 32)"}]')
                RETURNING id""", Long.class, project, nPlusOne, VISITS_SQL, PETS_SQL);

        AnalysisRepository before = new AnalysisRepository(db, new DataSourceTransactionManager(db.getDataSource()),
                json);
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .load().migrate();

        assertThat(db.queryForList("SELECT id FROM problem ORDER BY id", Long.class)).containsExactly(nPlusOne, fullScan);
        assertThat(db.queryForList("SELECT id FROM recommendation ORDER BY id", Long.class)).containsExactly(index, fix);
        assertThat(nPlusOne).isGreaterThan(40);
        assertThat(index).isGreaterThan(70);

        List<Problem> problems = before.problems(project, null, null, null);
        assertThat(problems).hasSize(2);
        Problem n = problems.stream().filter(p -> p.id() == nPlusOne).findFirst().orElseThrow();
        assertThat(n.status()).isEqualTo("OPEN");
        assertThat(n.endpoint()).isEqualTo("GET /owners");
        assertThat(n.statementSql()).isEqualTo(VISITS_SQL);
        assertThat(n.calls()).isEqualTo(31);
        assertThat(n.shareOfEndpointTime()).isEqualTo(0.62);
        assertThat(n.location()).isEqualTo(new StatementRow.Location("org.example.OwnerController", "processFindForm",
                112));
        assertThat(n.nPlusOne()).isEqualTo(new Problem.NPlusOne(PETS_SQL, 17, 15.5, 2));
        Problem f = problems.stream().filter(p -> p.id() == fullScan).findFirst().orElseThrow();
        assertThat(f.status()).isEqualTo("NOT_DETECTED");
        assertThat(f.fullScan()).isEqualTo(new Problem.FullScan("public", "owners", 20000, 1, "(last_name ~~ 'a%')"));

        List<Recommendation> recommendations = before.recommendations(project, null, null, null);
        Recommendation i = recommendations.stream().filter(r -> r.id() == index).findFirst().orElseThrow();
        assertThat(i.indexDdl()).startsWith("CREATE INDEX \"qopt_owners_last_name_pattern_idx\"");
        assertThat(i.ormChanges()).isNull();
        Recommendation r = recommendations.stream().filter(x -> x.id() == fix).findFirst().orElseThrow();
        assertThat(r.parentSql()).isEqualTo(PETS_SQL);
        assertThat(r.afterSqlTemplate()).contains("in ({ids})");
        assertThat(r.batchSize()).isEqualTo(32);
        assertThat(r.ormChanges()).hasSize(1);
        assertThat(r.status()).isEqualTo("UNVERIFIED");
        assertThat(db.queryForObject("SELECT table_name FROM index_recommendation WHERE recommendation_id = ?",
                String.class, index)).isEqualTo("owners");
        assertThat(db.queryForObject("SELECT count(*) FROM problem_detection WHERE analysis_run_id = ?",
                Integer.class, run)).isEqualTo(2);
    }
}
