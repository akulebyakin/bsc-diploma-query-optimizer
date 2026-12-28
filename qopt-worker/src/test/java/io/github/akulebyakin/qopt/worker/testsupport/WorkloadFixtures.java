package io.github.akulebyakin.qopt.worker.testsupport;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.worker.analysis.Fingerprints;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * SQL fixtures for the rows that other services write: projects (API), workload batches (ingest), registered snapshots
 * (API), and problems with recommendations where a test needs them without an analysis. Workload rows follow the
 * normalized layout of V7 (docs/database/design.md section 2) the way the ingest service stores them: shared values
 * once per project, the fingerprint computed with {@link Fingerprints}. Runs as {@code app_admin}.
 */
public final class WorkloadFixtures {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcTemplate admin;

    WorkloadFixtures(JdbcTemplate admin) {
        this.admin = admin;
    }

    /** A project as the API registers it: only the SHA-256 of a random key is stored. Returns its id. */
    public long project(String name) {
        byte[] digest = new byte[32];
        RANDOM.nextBytes(digest);
        return admin.queryForObject("INSERT INTO project (name, token_sha256) VALUES (?, ?) RETURNING id",
                Long.class, name, digest);
    }

    /** Stores a collector batch received now; returns the batch id. */
    public long batch(long projectId, EventBatch batch) {
        return batch(projectId, batch, Instant.now());
    }

    /** Stores a collector batch with the given receive time; returns the batch id. */
    public long batch(long projectId, EventBatch batch, Instant receivedAt) {
        long batchId = admin.queryForObject("""
                INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name,
                                          collector_version, dropped_events, statement_count)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                projectId, Timestamp.from(receivedAt), new Timestamp(batch.sentAtEpochMillis()),
                batch.protocolVersion(), batch.appName(), batch.collectorVersion(), batch.droppedEvents(),
                batch.statements().size());
        for (StatementEvent s : batch.statements()) {
            admin.update("""
                    INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id,
                                                 code_location_id, request_id, started_at, duration_ns, params,
                                                 batch_size, success, transaction_no)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?)""",
                    projectId, batchId, statementText(projectId, s.sql()), endpoint(projectId, s.endpoint()),
                    location(projectId, s.location()), s.requestId(), new Timestamp(s.startedAtEpochMillis()),
                    s.durationNanos(), JSON.writeValueAsString(s.params()), s.batchSize(), s.success(),
                    s.transaction());
        }
        // the requests and runs of the batch as the ingest service sums them up (ADR 0076)
        admin.update("""
                INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, database_ns,
                                           statement_count)
                SELECT project_id, request_id, max(endpoint_id), 'APPLICATION', min(started_at), sum(duration_ns),
                       count(*)
                FROM statement_event
                WHERE project_id = ? AND batch_id = ? AND request_id IS NOT NULL AND endpoint_id IS NOT NULL
                GROUP BY project_id, request_id
                ON CONFLICT (project_id, request_id) DO NOTHING""", projectId, batchId);
        return batchId;
    }

    private long statementText(long projectId, String sql) {
        String fingerprintSql = StatementFingerprint.normalize(sql);
        admin.update("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql) VALUES (?, ?, ?)
                ON CONFLICT (project_id, fingerprint) DO NOTHING""", projectId, sha256(fingerprintSql), fingerprintSql);
        admin.update("""
                INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                SELECT ?, ?, ?, id FROM query_fingerprint WHERE project_id = ? AND fingerprint = ?
                ON CONFLICT (project_id, sql_sha256) DO NOTHING""",
                projectId, sha256(sql), sql, projectId, StatementFingerprint.of(sql));
        return admin.queryForObject("SELECT id FROM statement_text WHERE project_id = ? AND sql_sha256 = ?",
                Long.class, projectId, sha256(sql));
    }

    private Long endpoint(long projectId, String name) {
        if (name == null) {
            return null;
        }
        admin.update("INSERT INTO endpoint (project_id, name) VALUES (?, ?) ON CONFLICT (project_id, name) DO NOTHING",
                projectId, name);
        return admin.queryForObject("SELECT id FROM endpoint WHERE project_id = ? AND name = ?", Long.class,
                projectId, name);
    }

    private Long location(long projectId, CodeLocation l) {
        if (l == null || l.className() == null || l.methodName() == null) {
            return null;
        }
        admin.update("""
                INSERT INTO code_location (project_id, class_name, method_name, line_number) VALUES (?, ?, ?, ?)
                ON CONFLICT (project_id, class_name, method_name, line_number) DO NOTHING""",
                projectId, l.className(), l.methodName(), l.lineNumber());
        return admin.queryForObject("""
                SELECT id FROM code_location
                WHERE project_id = ? AND class_name = ? AND method_name = ? AND line_number = ?""",
                Long.class, projectId, l.className(), l.methodName(), l.lineNumber());
    }

    /** A registered snapshot file as the API registers it; returns its id. */
    public long snapshot(long projectId, String fileName) {
        return admin.queryForObject("""
                INSERT INTO database_snapshot (project_id, file_name, file_sha256, size_bytes, server_version)
                VALUES (?, ?, ?, 1048576, '18.0') RETURNING id""", Long.class, projectId, fileName,
                sha256(fileName + RANDOM.nextLong()));
    }

    /** A snapshot that was uploaded through the site and stored under {@code storedName} (ADR 0078). */
    public long uploadedSnapshot(long projectId, String fileName, String storedName) {
        long id = snapshot(projectId, fileName);
        admin.update("UPDATE database_snapshot SET stored_name = ? WHERE id = ?", storedName, id);
        return id;
    }

    /** Marks a snapshot as deleted, as the API does. */
    public void deleteSnapshot(long id) {
        admin.update("UPDATE database_snapshot SET file_deleted_at = now() WHERE id = ?", id);
    }

    /**
     * A full-scan problem of the recorded statement {@code sql} with one recommendation of the given kind (and, for an
     * index, its DDL); returns the recommendation id.
     */
    public long recommendation(long projectId, String sql, String kind, String indexDdl) {
        long fingerprint = admin.queryForObject("""
                SELECT fingerprint_id FROM statement_text WHERE project_id = ? AND normalized_sql = ?""", Long.class,
                projectId, sql);
        long problem = admin.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id)
                VALUES (?, ?, 'FULL_SCAN', ?) RETURNING id""", Long.class, projectId,
                sha256("problem" + RANDOM.nextLong()), fingerprint);
        long recommendation = admin.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, before_sql)
                VALUES (?, ?, ?, ?, 'Index owners.last_name', ?) RETURNING id""", Long.class, projectId, problem,
                sha256("recommendation" + RANDOM.nextLong()), kind, sql);
        if (indexDdl != null) {
            admin.update("""
                    INSERT INTO index_recommendation (recommendation_id, table_schema, table_name, index_ddl)
                    VALUES (?, 'public', 'owners', ?)""", recommendation, indexDdl);
        }
        return recommendation;
    }

    /** Queues a verification as the API does ({@code verification_run}, status QUEUED); returns its id. */
    public long queueVerification(long projectId, long recommendationId, long snapshotId) {
        return admin.queryForObject("""
                INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, repetitions, warmup_runs,
                                              order_seed, synthesis_seed)
                VALUES (?, ?, ?, 10, 3, 1, 1) RETURNING id""", Long.class, projectId, recommendationId, snapshotId);
    }

    public String status(long verificationId) {
        return admin.queryForObject("SELECT status FROM verification_run WHERE id = ?", String.class, verificationId);
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
