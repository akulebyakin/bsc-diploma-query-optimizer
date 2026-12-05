package io.github.akulebyakin.qopt.api.live.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Reads of the live telemetry from the workload tables of {@code qopt-ingest} ({@code ingest_batch},
 * {@code statement_event}, {@code endpoint}), which this service reads but does not map as entities. Counts and times
 * only: no SQL text, parameters or keys are read. Every statement uses the index {@code (project_id, ...)} of its
 * table. The database is the source of truth (ADR 0018); Redis only keeps the sliding window and fans events out.
 */
@Repository
public class LiveIngestReads {

    private static final String TOTALS = """
            SELECT (SELECT count(*) FROM statement_event e WHERE e.project_id = p.id) AS statements,
                   (SELECT count(*) FROM ingest_batch b WHERE b.project_id = p.id) AS batches,
                   (SELECT count(*) FROM endpoint en WHERE en.project_id = p.id) AS endpoints,
                   (SELECT max(b.received_at) FROM ingest_batch b WHERE b.project_id = p.id) AS last_received_at
              FROM project p
             WHERE p.id = :projectId
            """;

    private static final String BATCH = """
            SELECT id, received_at, statement_count FROM ingest_batch WHERE project_id = :projectId AND id = :batchId
            """;

    private static final String RECENT = """
            SELECT id, received_at, statement_count FROM ingest_batch
             WHERE project_id = :projectId AND received_at >= :since
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public LiveIngestReads(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Cumulative figures of a project; empty for an unknown project. */
    public Optional<Totals> totals(long projectId) {
        return jdbc.query(TOTALS, Map.of("projectId", projectId), (rs, row) -> new Totals(rs.getLong("statements"),
                rs.getLong("batches"), rs.getLong("endpoints"), instant(rs.getTimestamp("last_received_at"))))
                .stream().findFirst();
    }

    /** One stored batch of the project; empty when it does not exist (or belongs to another project). */
    public Optional<BatchRow> batch(long projectId, long batchId) {
        return jdbc.query(BATCH, Map.of("projectId", projectId, "batchId", batchId), (rs, row) -> toBatch(rs))
                .stream().findFirst();
    }

    /** Batches of the project received at or after {@code since}; seeds an empty window. */
    public List<BatchRow> receivedSince(long projectId, Instant since) {
        return jdbc.query(RECENT, Map.of("projectId", projectId, "since", Timestamp.from(since)),
                (rs, row) -> toBatch(rs));
    }

    private static BatchRow toBatch(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new BatchRow(rs.getLong("id"), rs.getTimestamp("received_at").toInstant(), rs.getInt("statement_count"));
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    /**
     * @param statements     all statements stored for the project
     * @param batches        all batches stored for the project
     * @param endpoints      distinct endpoints recorded for the project
     * @param lastReceivedAt when the newest batch was stored; {@code null} before the first
     */
    public record Totals(long statements, long batches, long endpoints, Instant lastReceivedAt) {
    }

    /** One {@code ingest_batch} row: id, time the ingest service stored it, number of statements in it. */
    public record BatchRow(long id, Instant receivedAt, int statements) {
    }
}
