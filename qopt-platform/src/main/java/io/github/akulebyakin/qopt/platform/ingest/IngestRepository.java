package io.github.akulebyakin.qopt.platform.ingest;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;

import io.github.akulebyakin.qopt.platform.analysis.Fingerprints;
import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class IngestRepository {

    private static final int JDBC_BATCH = 500;

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    IngestRepository(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /**
     * Stores the batch and all its statements in one transaction; returns the batch id. The statement fingerprint
     * (US2.1) is computed here, so an analysis running concurrently never sees a statement without one.
     */
    @Transactional
    public long store(long projectId, EventBatch batch, Instant receivedAt) {
        Long batchId = jdbc.queryForObject("""
                INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name,
                                          collector_version, dropped_events, statement_count)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                projectId, Timestamp.from(receivedAt), new Timestamp(batch.sentAtEpochMillis()),
                batch.protocolVersion(), batch.appName(), batch.collectorVersion(), batch.droppedEvents(),
                batch.statements().size());
        jdbc.batchUpdate("""
                INSERT INTO statement_event (project_id, batch_id, request_id, endpoint, started_at, duration_ns,
                                             normalized_sql, params, location_class, location_method,
                                             location_line, batch_size, success, fingerprint)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?)""",
                batch.statements(), JDBC_BATCH, (ps, s) -> {
                    CodeLocation location = s.location();
                    ps.setLong(1, projectId);
                    ps.setLong(2, batchId);
                    ps.setString(3, s.requestId());
                    ps.setString(4, s.endpoint());
                    ps.setTimestamp(5, new Timestamp(s.startedAtEpochMillis()));
                    ps.setLong(6, s.durationNanos());
                    ps.setString(7, s.sql());
                    ps.setString(8, json.writeValueAsString(s.params()));
                    ps.setString(9, location == null ? null : location.className());
                    ps.setString(10, location == null ? null : location.methodName());
                    if (location == null) {
                        ps.setNull(11, Types.INTEGER);
                    } else {
                        ps.setInt(11, location.lineNumber());
                    }
                    ps.setInt(12, s.batchSize());
                    ps.setBoolean(13, s.success());
                    ps.setString(14, Fingerprints.of(s.sql()));
                });
        return batchId;
    }
}
