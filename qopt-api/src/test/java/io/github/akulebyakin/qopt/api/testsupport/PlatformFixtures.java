package io.github.akulebyakin.qopt.api.testsupport;

import java.time.Duration;
import java.util.UUID;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Rows for the feature tests, written as {@code app_admin} through the normal tables (so every trigger fires). Each
 * call creates new rows with unique names, so tests never depend on each other or on the synthetic test data.
 */
public final class PlatformFixtures {

    private final JdbcTemplate admin = ApiDatabase.adminJdbc();

    /** The administrator connection, for checks of what the service wrote. */
    public JdbcTemplate admin() {
        return admin;
    }

    /** A platform account with the given roles; returns its ID. */
    public long user(String fullName, PlatformRole... roles) {
        long id = admin.queryForObject("INSERT INTO user_account (email, full_name) VALUES (?, ?) RETURNING id",
                Long.class, "user-" + unique() + "@example.org", fullName);
        for (PlatformRole role : roles) {
            admin.update("INSERT INTO user_role (user_id, role_code) VALUES (?, ?)", id, role.name());
        }
        return id;
    }

    /** A project; returns its ID. */
    public long project() {
        String name = "project-" + unique();
        return admin.queryForObject("""
                INSERT INTO project (name, token_sha256) VALUES (?, sha256(convert_to(?, 'UTF8')))
                RETURNING id""", Long.class, name, name);
    }

    /** A registered database copy of the project; returns its ID. */
    public long snapshot(long projectId, Long registeredBy) {
        String file = "copy-" + unique() + ".dump";
        return admin.queryForObject("""
                INSERT INTO database_snapshot (project_id, file_name, file_sha256, size_bytes, server_version,
                                               registered_by_user_id)
                VALUES (?, ?, encode(sha256(convert_to(?, 'UTF8')), 'hex'), 52428800, '18.0', ?)
                RETURNING id""", Long.class, projectId, file, file, registeredBy);
    }

    /** What {@link #suggestion} created. */
    public record Suggestion(long projectId, long endpointId, long fingerprintId, long statementTextId,
            long problemId, long recommendationId, String endpoint) {
    }

    /** A full-scan problem on {@code GET /owners} with an index recommendation, without recorded requests. */
    public Suggestion suggestion(long projectId) {
        return suggestion(projectId, "select o.id from owners o where o.last_name like ?");
    }

    /** A full-scan problem on {@code GET /owners} whose statement is {@code sql}, with an index recommendation. */
    public Suggestion suggestion(long projectId, String sql) {
        String endpoint = "GET /owners";
        long endpointId = admin.queryForObject("""
                INSERT INTO endpoint (project_id, name) VALUES (?, ?)
                ON CONFLICT ON CONSTRAINT endpoint_name_uq DO UPDATE SET name = EXCLUDED.name RETURNING id""",
                Long.class, projectId, endpoint);
        long fingerprintId = admin.queryForObject("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
                VALUES (?, encode(sha256(convert_to(?, 'UTF8')), 'hex'), ?) RETURNING id""",
                Long.class, projectId, sql, sql);
        long textId = admin.queryForObject("""
                INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                VALUES (?, encode(sha256(convert_to(?, 'UTF8')), 'hex'), ?, ?) RETURNING id""",
                Long.class, projectId, sql, sql, fingerprintId);
        long problemId = admin.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id, endpoint_id, first_detected_at,
                                     last_detected_at)
                VALUES (?, encode(sha256(convert_to(?, 'UTF8')), 'hex'), 'FULL_SCAN', ?, ?, now(), now())
                RETURNING id""", Long.class, projectId, unique(), fingerprintId, endpointId);
        long recommendationId = admin.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, origin, summary,
                                            before_sql)
                VALUES (?, ?, encode(sha256(convert_to(?, 'UTF8')), 'hex'), 'CREATE_INDEX', 'DETECTOR',
                        'Index on owners(last_name) for prefix search', ?)
                RETURNING id""", Long.class, projectId, problemId, unique(), sql);
        admin.update("""
                INSERT INTO index_recommendation (recommendation_id, table_schema, table_name, index_ddl)
                VALUES (?, 'public', 'owners', 'CREATE INDEX qopt_owners_last_name_idx ON public.owners (last_name)')""",
                recommendationId);
        return new Suggestion(projectId, endpointId, fingerprintId, textId, problemId, recommendationId, endpoint);
    }

    /** {@code requests} recorded requests of the suggestion's endpoint that ran its statement {@code age} ago. */
    public void requests(Suggestion s, int requests, Duration age) {
        requests(s, requests, age, "req-" + unique() + "-");
    }

    private void requests(Suggestion s, int requests, Duration age, String idPrefix) {
        long batchId = admin.queryForObject("""
                INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name,
                                          collector_version, dropped_events, statement_count)
                VALUES (?, now(), now(), 1, 'petclinic', '0.1.0', 0, ?) RETURNING id""",
                Long.class, s.projectId(), requests);
        admin.update("""
                INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, request_id,
                                             started_at, duration_ns, params, batch_size, success)
                SELECT ?, ?, ?, ?, ? || g, now() - make_interval(secs => ?), 9000000,
                       (SELECT coalesce(jsonb_agg(jsonb_build_object('index', n, 'type', 'VARCHAR')), '[]')
                          FROM statement_text t,
                               generate_series(1, length(regexp_replace(t.normalized_sql, '[^?]', '', 'g'))) AS n
                         WHERE t.id = ?), 1, true
                FROM generate_series(1, ?) AS g""",
                s.projectId(), batchId, s.statementTextId(), s.endpointId(), idPrefix, age.toSeconds(), s.statementTextId(),
                requests);
    }

    /** {@code runs} runs of a job {@code age} ago: each sent the statement twice and spent 24 ms in the database. */
    public void backgroundRuns(Suggestion s, String job, int runs, Duration age) {
        long endpointId = admin.queryForObject("INSERT INTO endpoint (project_id, name) VALUES (?, ?) RETURNING id",
                Long.class, s.projectId(), job);
        String prefix = "run-" + unique() + "-";
        for (int execution = 0; execution < 2; execution++) {
            requests(new Suggestion(s.projectId(), endpointId, s.fingerprintId(), s.statementTextId(), s.problemId(),
                    s.recommendationId(), job), runs, age, prefix);
        }
        admin.update("""
                INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, duration_ns,
                                           database_ns, statement_count)
                SELECT ?, ? || g, ?, 'APPLICATION', now() - make_interval(secs => ?), 30000000, 24000000, 3
                FROM generate_series(1, ?) AS g""", s.projectId(), prefix, endpointId, age.toSeconds(), runs);
    }

    /** A queued verification inserted directly (as an earlier request would have); returns its ID. */
    public long queuedVerification(Suggestion s, long snapshotId, Long requestedBy) {
        return admin.queryForObject("""
                INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, requested_by_user_id,
                                              order_seed, synthesis_seed)
                VALUES (?, ?, ?, ?, 1, 2) RETURNING id""", Long.class, s.projectId(), s.recommendationId(),
                snapshotId, requestedBy);
    }

    /** What the worker does when it claims a job: RUNNING with a start time. */
    public void claim(long verificationId) {
        admin.update("UPDATE verification_run SET status = 'RUNNING', started_at = now() WHERE id = ?",
                verificationId);
    }

    /**
     * What the worker stores after a replay (its {@code VerificationRepository.storeResult}): conditions and plans,
     * 3 warm-up and {@code measured} runs per variant (before 100 ms, after 10 ms), and the verdict IMPROVES, whose
     * trigger finishes the job (DONE) and marks the recommendation VERIFIED.
     */
    public void finish(long verificationId, int measured) {
        admin.update("""
                UPDATE verification_run
                SET latency_ms = 0.5, cpu_limit = 2.0, memory_limit_mb = 1024,
                    image_digest = 'sha256:' || encode(sha256(convert_to('postgres:18.0', 'UTF8')), 'hex'),
                    evidence = '{"beforePlans":[{"label":"q1","json":"[{\\"Plan\\":{\\"Node Type\\":\\"Seq Scan\\"}}]"}],
                                 "afterPlans":[{"label":"q1","json":"[{\\"Plan\\":{\\"Node Type\\":\\"Index Scan\\"}}]"}],
                                 "beforeQueries":[{"label":"child","sql":"select c","statements":2,"nanos":90}],
                                 "afterQueries":[{"label":"batch","sql":"select b","statements":1,"nanos":9}]}'
                WHERE id = ?""", verificationId);
        int runs = 2 * (3 + measured);
        admin.update("""
                INSERT INTO verification_measurement (verification_run_id, sequence_no, variant, is_warmup,
                                                      duration_ns, statement_count)
                SELECT ?, g, CASE WHEN g % 2 = 1 THEN 'BEFORE' ELSE 'AFTER' END, g <= 6,
                       CASE WHEN g % 2 = 1 THEN 100000000 ELSE 10000000 END, 2
                FROM generate_series(1, ?) AS g""", verificationId, runs);
        admin.update("""
                INSERT INTO verification_verdict (verification_run_id, verdict, ratio, ci_lower, ci_upper, welch_df,
                                                  baseline_cv, harmful)
                VALUES (?, 'IMPROVES', 0.1, 0.09, 0.11, 18.0, 0.03, false)""", verificationId);
    }

    /** A finished analysis run of the project with {@code problems} detections of the problem; returns its ID. */
    public long analysisRun(long projectId, Long snapshotId, Duration age, long problemId, int detections) {
        long runId = admin.queryForObject("""
                INSERT INTO analysis_run (project_id, snapshot_id, started_at, finished_at, statements, requests,
                                          n_plus_one_threshold, full_scan_row_threshold, full_scan_status)
                VALUES (?, ?, now() - make_interval(secs => ?), now() - make_interval(secs => ?) + interval '2 seconds',
                        1026, 74, 10, 10000, ?) RETURNING id""", Long.class, projectId, snapshotId, age.toSeconds(),
                age.toSeconds(), snapshotId == null ? "SKIPPED" : "DONE");
        if (detections > 0) {
            admin.update("""
                    INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls,
                                                   total_duration_ns, share_of_endpoint_time)
                    VALUES (?, ?, ?, 40, 360000000, 0.5)""", problemId, runId, projectId);
        }
        return runId;
    }

    public static String unique() {
        return UUID.randomUUID().toString();
    }
}
