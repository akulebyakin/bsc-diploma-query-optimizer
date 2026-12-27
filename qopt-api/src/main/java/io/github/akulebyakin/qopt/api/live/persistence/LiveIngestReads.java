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
 * {@code statement_event}, {@code endpoint}), which this service reads but does not map as entities. Counts, times
 * and endpoint names only: no SQL text, parameters or keys are read. Every statement starts from an index on
 * {@code project_id} of its table. The database is the source of truth (ADR 0018); Redis only keeps the sliding window and fans events out.
 */
@Repository
public class LiveIngestReads {

    /**
     * Read on every live event, so the statements are summed from the batches: counting {@code statement_event} takes
     * longer with every statement a project has ever sent (docs/realtime/README.md, "Load").
     */
    private static final String TOTALS = """
            SELECT (SELECT coalesce(sum(b.statement_count), 0) FROM ingest_batch b
                     WHERE b.project_id = p.id) AS statements,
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

    /**
     * Statement time per endpoint over the batches received since a moment: the same definitions as
     * {@code mv_endpoint_daily_stats} (mean and 95th percentile of {@code duration_ns}, statements, distinct
     * requests), slowest first. Reads {@code ingest_batch} by {@code (project_id, received_at)} and
     * {@code statement_event} by {@code batch_id}; statements outside an HTTP request have no endpoint and are left
     * out.
     */
    private static final String ENDPOINT_LATENCY = """
            SELECT en.name,
                   count(*) AS statements,
                   count(DISTINCT e.request_id) AS requests,
                   avg(e.duration_ns) AS mean_duration_ns,
                   percentile_cont(0.95) WITHIN GROUP (ORDER BY e.duration_ns) AS p95_duration_ns
              FROM ingest_batch b
              JOIN statement_event e ON e.batch_id = b.id AND e.project_id = b.project_id
              JOIN endpoint en ON en.id = e.endpoint_id AND en.project_id = e.project_id
             WHERE b.project_id = :projectId AND b.received_at >= :since
             GROUP BY en.id, en.name
             ORDER BY p95_duration_ns DESC, en.name
             LIMIT :limit
            """;

    private static final String REQUESTS = """
            SELECT count(*) FROM request_event WHERE project_id = :projectId AND started_at >= :since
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

    /**
     * The {@code limit} endpoints with the highest 95th percentile of statement time among the batches received at
     * or after {@code since}; empty when no statement of an endpoint arrived.
     */
    public List<EndpointLatency> endpointLatency(long projectId, Instant since, int limit) {
        return jdbc.query(ENDPOINT_LATENCY,
                Map.of("projectId", projectId, "since", Timestamp.from(since), "limit", limit),
                (rs, row) -> new EndpointLatency(rs.getString("name"), rs.getLong("statements"),
                        rs.getLong("requests"), rs.getDouble("mean_duration_ns"), rs.getDouble("p95_duration_ns")));
    }

    /** HTTP requests of the project that started at or after {@code since}. */
    public long requestsSince(long projectId, Instant since) {
        return jdbc.query(REQUESTS, Map.of("projectId", projectId, "since", Timestamp.from(since)),
                (rs, row) -> rs.getLong(1)).getFirst();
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

    /**
     * Statement time of one endpoint in a window.
     *
     * @param name           HTTP method and route template, e.g. {@code GET /owners/{id}}
     * @param statements     statements of the endpoint in the window
     * @param requests       distinct request ids among them
     * @param meanDurationNs mean statement time in nanoseconds
     * @param p95DurationNs  95th percentile of the statement time in nanoseconds (interpolated)
     */
    public record EndpointLatency(String name, long statements, long requests, double meanDurationNs,
            double p95DurationNs) {
    }

    /** One {@code ingest_batch} row: id, time the ingest service stored it, number of statements in it. */
    public record BatchRow(long id, Instant receivedAt, int statements) {
    }
}
