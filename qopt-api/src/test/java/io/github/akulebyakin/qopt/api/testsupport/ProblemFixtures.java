package io.github.akulebyakin.qopt.api.testsupport;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Builds problems, suggestions and verifications in a project of their own, as the worker would store them, so that a
 * test neither depends on nor changes the shared synthetic test data. Writes as {@code app_admin}; the database
 * triggers run as in production (a stored verdict finishes the verification and marks the suggestion VERIFIED).
 */
public final class ProblemFixtures {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate db = ApiDatabase.adminJdbc();

    /** A project with one database copy, one endpoint, one place in code and one finished analysis run. */
    public record Project(long id, long snapshotId, long runId, long endpointId, long locationId, String endpoint) {
    }

    /** A new project; {@code fullScanStatus} of its analysis run is DONE, PARTIAL or SKIPPED. */
    public Project project(String fullScanStatus) {
        int n = SEQUENCE.incrementAndGet();
        long projectId = db.queryForObject("INSERT INTO project (name, token_sha256) VALUES (?, decode(?, 'hex')) "
                + "RETURNING id", Long.class, "b9-fixture-" + n + "-" + hex(4), hex(32));
        long snapshotId = db.queryForObject("INSERT INTO database_snapshot (project_id, file_name, file_sha256, "
                + "size_bytes, server_version) VALUES (?, 'copy.dump', ?, 1024, '18') RETURNING id", Long.class,
                projectId, hex(32));
        String endpoint = "GET /owners/" + n;
        long endpointId = db.queryForObject("INSERT INTO endpoint (project_id, name) VALUES (?, ?) RETURNING id",
                Long.class, projectId, endpoint);
        long locationId = db.queryForObject("INSERT INTO code_location (project_id, class_name, method_name, "
                + "line_number) VALUES (?, 'org.example.owner.OwnerController', 'showOwner', 42) RETURNING id",
                Long.class, projectId);
        long runId = analysisRun(projectId, "SKIPPED".equals(fullScanStatus) ? null : snapshotId, fullScanStatus);
        return new Project(projectId, snapshotId, runId, endpointId, locationId, endpoint);
    }

    /** A finished analysis run of the project, started a minute ago. */
    public long analysisRun(long projectId, Long snapshotId, String fullScanStatus) {
        return db.queryForObject("INSERT INTO analysis_run (project_id, snapshot_id, started_at, finished_at, "
                + "statements, requests, n_plus_one_threshold, full_scan_row_threshold, full_scan_status) "
                + "VALUES (?, ?, now() - interval '1 minute', now(), 100, 10, 10, 10000, ?) RETURNING id", Long.class,
                projectId, snapshotId, fullScanStatus);
    }

    /** An N+1 problem on the project's endpoint, detected by its run, with evidence. */
    public long nPlusOneProblem(Project project, String sql, long calls, double share, int repeatMax) {
        long problemId = problem(project, "N_PLUS_ONE", sql, calls, share);
        db.update("INSERT INTO n_plus_one_evidence (problem_id, analysis_run_id, repeat_max, repeat_median, "
                + "affected_requests) VALUES (?, ?, ?, 2, 7)", problemId, project.runId(), repeatMax);
        return problemId;
    }

    /** A full-scan problem of the project's endpoint, detected by its run, with evidence. */
    public long fullScanProblem(Project project, String sql, String table, double tableRows, long calls,
            double share) {
        long problemId = problem(project, "FULL_SCAN", sql, calls, share);
        db.update("INSERT INTO full_scan_evidence (problem_id, analysis_run_id, table_schema, table_name, "
                + "table_rows, plan_rows, scan_filter) VALUES (?, ?, 'public', ?, ?, 12, '(last_name ~~ ''D%'')')",
                problemId, project.runId(), table, tableRows);
        return problemId;
    }

    /** A problem with one detection by the project's run, and no evidence. */
    public long problem(Project project, String type, String sql, long calls, double share) {
        long fingerprintId = db.queryForObject("INSERT INTO query_fingerprint (project_id, fingerprint, "
                + "fingerprint_sql) VALUES (?, ?, ?) RETURNING id", Long.class, project.id(), hex(32), sql);
        long problemId = db.queryForObject("INSERT INTO problem (project_id, problem_key, type, fingerprint_id, "
                + "endpoint_id, code_location_id, first_detected_at, last_detected_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, now() - interval '2 hours', now() - interval '1 hour') RETURNING id",
                Long.class, project.id(), hex(32), type, fingerprintId, project.endpointId(), project.locationId());
        db.update("INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls, total_duration_ns, "
                + "share_of_endpoint_time) VALUES (?, ?, ?, ?, ?, ?)", problemId, project.runId(), project.id(), calls,
                calls * 2_500_000L, share);
        return problemId;
    }

    /** One fact of the problem's detection by the project's run. */
    public void fact(Project project, long problemId, int position, String name, String value) {
        db.update("INSERT INTO problem_fact (problem_id, analysis_run_id, position, name, label, value) "
                + "VALUES (?, ?, ?, ?, ?, ?)", problemId, project.runId(), position, name, name, value);
    }

    /** Moves the last detection of a problem into the past (for the period filter). */
    public void detectedDaysAgo(long problemId, int days) {
        db.update("UPDATE problem SET first_detected_at = now() - make_interval(days => ?) - interval '1 hour', "
                + "last_detected_at = now() - make_interval(days => ?) WHERE id = ?", days, days, problemId);
    }

    public void markNotDetected(long problemId) {
        db.update("UPDATE problem SET status = 'NOT_DETECTED' WHERE id = ?", problemId);
    }

    /** A {@code CREATE INDEX} suggestion of a problem. */
    public long indexSuggestion(Project project, long problemId, String summary) {
        long id = recommendation(project, problemId, "CREATE_INDEX", summary,
                "select o.id from owners o where o.last_name like ?");
        db.update("INSERT INTO index_recommendation (recommendation_id, table_schema, table_name, index_ddl) "
                + "VALUES (?, 'public', 'owners', 'CREATE INDEX owners_last_name_idx ON owners (last_name)')", id);
        return id;
    }

    /** An N+1 fix with a batch size, an after-variant, a supporting index and one ORM change. */
    public long ormSuggestion(Project project, long problemId, String summary) {
        long id = recommendation(project, problemId, "N_PLUS_ONE_FIX", summary,
                "select v.id from visits v where v.pet_id = ?");
        db.update("INSERT INTO orm_fix_recommendation (recommendation_id, association, parent_table, child_table, "
                + "fk_column, batch_size, after_sql_template, supporting_index_ddl, orm_changes) "
                + "VALUES (?, 'Pet.visits', 'pets', 'visits', 'pet_id', 20, "
                + "'select v.id from visits v where v.pet_id = any(?)', "
                + "'CREATE INDEX visits_pet_id_idx ON visits (pet_id)', "
                + "'[{\"type\": \"BATCH_SIZE\", \"target\": \"Pet.visits\", \"snippet\": \"@BatchSize(size = 20)\"}]')",
                id);
        return id;
    }

    /** A query rewrite with an explanation, replaying a statement that changes data (not verifiable, I-06). */
    public long rewriteSuggestion(Project project, long problemId, String summary, String beforeSql) {
        long id = recommendation(project, problemId, "QUERY_REWRITE", summary, beforeSql);
        db.update("INSERT INTO rewrite_recommendation (recommendation_id, rewritten_sql, explanation) "
                + "VALUES (?, 'update owners set city = ? where id = any(?)', 'One statement instead of one per row')",
                id);
        return id;
    }

    private long recommendation(Project project, long problemId, String kind, String summary, String beforeSql) {
        return db.queryForObject("INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, "
                + "summary, before_sql) VALUES (?, ?, ?, ?, ?, ?) RETURNING id", Long.class, project.id(), problemId,
                hex(32), kind, summary, beforeSql);
    }

    /**
     * A finished verification with a verdict; storing the verdict finishes the run and marks an UNVERIFIED suggestion
     * VERIFIED (database trigger). {@code ratio} is after / before.
     */
    public long finishedVerification(Project project, long recommendationId, String verdict, double ratio) {
        long runId = db.queryForObject("INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, "
                + "status, requested_at, started_at, order_seed, synthesis_seed) "
                + "VALUES (?, ?, ?, 'RUNNING', now() - interval '10 minutes', now() - interval '9 minutes', 1, 2) "
                + "RETURNING id", Long.class, project.id(), recommendationId, project.snapshotId());
        db.update("INSERT INTO verification_verdict (verification_run_id, verdict, ratio, ci_lower, ci_upper, "
                + "welch_df, baseline_cv, harmful) VALUES (?, ?, ?, ?, ?, 18, 0.03, false)", runId, verdict, ratio,
                ratio * 0.9, ratio * 1.1);
        return runId;
    }

    /** A queued verification (the only active one allowed per suggestion). */
    public long queuedVerification(Project project, long recommendationId) {
        return db.queryForObject("INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, "
                + "order_seed, synthesis_seed) VALUES (?, ?, ?, 3, 4) RETURNING id", Long.class, project.id(),
                recommendationId, project.snapshotId());
    }

    /**
     * One recorded request of the project's endpoint with the given statements in order: {@code true} runs the
     * problem's statement, {@code false} another one.
     */
    public void request(Project project, long problemId, boolean... repeated) {
        long batchId = db.queryForObject("INSERT INTO ingest_batch (project_id, sent_at, protocol_version, app_name, "
                + "collector_version, dropped_events, statement_count) VALUES (?, now(), 1, 'fixture', '1', 0, ?) "
                + "RETURNING id", Long.class, project.id(), repeated.length);
        long fingerprintId = db.queryForObject("SELECT fingerprint_id FROM problem WHERE id = ?", Long.class,
                problemId);
        long repeatedText = statementText(project, fingerprintId);
        long otherFingerprint = db.queryForObject("INSERT INTO query_fingerprint (project_id, fingerprint, "
                + "fingerprint_sql) VALUES (?, ?, 'select o.id from owners o where o.id = ?') RETURNING id",
                Long.class, project.id(), hex(32));
        long otherText = statementText(project, otherFingerprint);
        String requestId = "req-" + hex(6);
        for (int i = 0; i < repeated.length; i++) {
            db.update("INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, "
                    + "code_location_id, request_id, started_at, duration_ns, success) "
                    + "VALUES (?, ?, ?, ?, ?, ?, now() - interval '1 hour' + make_interval(secs => ?), 1000, true)",
                    project.id(), batchId, repeated[i] ? repeatedText : otherText, project.endpointId(),
                    project.locationId(), requestId, i);
        }
    }

    private long statementText(Project project, long fingerprintId) {
        return db.queryForObject("INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id) "
                + "SELECT ?, ?, fingerprint_sql, id FROM query_fingerprint WHERE id = ? RETURNING id", Long.class,
                project.id(), hex(32), fingerprintId);
    }

    /** A new active user with the given full name and roles; returns its ID. */
    public long user(String fullName, String... roles) {
        long id = db.queryForObject("INSERT INTO user_account (email, full_name) VALUES (?, ?) RETURNING id",
                Long.class, "b9-" + hex(6) + "@example.org", fullName);
        for (String role : roles) {
            db.update("INSERT INTO user_role (user_id, role_code) VALUES (?, ?)", id, role);
        }
        return id;
    }

    /** Status of a suggestion as stored. */
    public String status(long recommendationId) {
        return db.queryForObject("SELECT status FROM recommendation WHERE id = ?", String.class, recommendationId);
    }

    /** The database connection of the fixtures ({@code app_admin}). */
    public JdbcTemplate jdbc() {
        return db;
    }

    static String hex(int bytes) {
        byte[] value = new byte[bytes];
        RANDOM.nextBytes(value);
        return HexFormat.of().formatHex(value);
    }
}
