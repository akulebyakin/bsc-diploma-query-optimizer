package io.github.akulebyakin.qopt.api.live.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Queries inside the runs of one endpoint (ADR 0101) from {@code request_event} and {@code statement_event}, which
 * {@code qopt-ingest} writes. Executions with the same fingerprint from the same place in the code are one query.
 */
@Repository
public class RunQueryReads {

    private static final String NEWEST = """
            SELECT request_id, started_at, duration_ns, database_ns, statement_count
              FROM request_event
             WHERE endpoint_id = :endpointId AND started_at >= :from
               AND (CAST(:source AS varchar) IS NULL OR source = :source)
             ORDER BY started_at DESC, request_id
             LIMIT :limit
            """;

    private static final String SLOWEST = """
            SELECT request_id, started_at, duration_ns, database_ns, statement_count
              FROM request_event
             WHERE endpoint_id = :endpointId AND started_at >= :from AND started_at < :to
               AND duration_ns IS NOT NULL
               AND (CAST(:source AS varchar) IS NULL OR source = :source)
             ORDER BY duration_ns DESC, started_at DESC, request_id
             LIMIT 1
            """;

    /** The hour of the longest run: a few rows per hour instead of every run of a long period. */
    private static final String SLOWEST_HOUR = """
            SELECT hour
              FROM endpoint_hourly
             WHERE project_id = :projectId AND endpoint_id = :endpointId AND hour >= :from
               AND max_duration_ns IS NOT NULL
               AND (CAST(:source AS varchar) IS NULL OR source = :source)
             ORDER BY max_duration_ns DESC, hour DESC
             LIMIT 1
            """;

    private static final String PLACE = """
            LEFT JOIN code_location l ON l.id = q.code_location_id
            """;

    private static final String AVERAGE = """
            WITH per_run AS (
                SELECT e.request_id, t.fingerprint_id, e.code_location_id, min(t.id) AS text_id, count(*) AS executions,
                       sum(e.duration_ns) AS duration_ns, sum(e.rows_read) AS rows_read, count(e.rows_read) AS counted,
                       extract(epoch FROM min(e.started_at) - min(r.started_at)) AS offset_s
                  FROM statement_event e
                  JOIN request_event r ON r.project_id = e.project_id AND r.request_id = e.request_id
                  JOIN statement_text t ON t.id = e.statement_text_id
                 WHERE e.project_id = :projectId AND e.request_id IN (:runs)
                 GROUP BY e.request_id, t.fingerprint_id, e.code_location_id),
            q AS (
                SELECT fingerprint_id, code_location_id, min(text_id) AS text_id, count(*) AS runs,
                       sum(executions) AS executions, sum(duration_ns) AS duration_ns,
                       sum(rows_read) / nullif(sum(counted), 0) AS rows_read, avg(offset_s) AS offset_s
                  FROM per_run
                 GROUP BY fingerprint_id, code_location_id)
            SELECT t.normalized_sql, l.class_name, l.method_name, l.line_number, q.runs, q.executions, q.duration_ns,
                   q.rows_read
              FROM q
              JOIN statement_text t ON t.id = q.text_id
            """ + PLACE + " ORDER BY q.offset_s, q.text_id, q.code_location_id";

    /**
     * Executions of one run. Those of one query that start within the same {@code step} are one row, so a run with
     * thousands of executions stays small.
     */
    private static final String OF_RUN = """
            WITH q AS (
                SELECT t.fingerprint_id, e.code_location_id, min(min(t.id)) OVER same AS text_id, x.step,
                       count(*) AS executions, sum(e.duration_ns) AS duration_ns, sum(e.rows_read) AS rows_read,
                       count(e.rows_read) AS counted, min(x.start_ns) AS start_ns,
                       max(x.start_ns + e.duration_ns) AS end_ns, min(min(e.id)) OVER same AS first_id,
                       min(min(x.start_ns)) OVER same AS first_ns
                  FROM statement_event e
                  JOIN statement_text t ON t.id = e.statement_text_id
                 CROSS JOIN LATERAL (
                       SELECT CAST(extract(epoch FROM e.started_at - :startedAt) * 1000000000 AS bigint) AS start_ns,
                              CAST(floor(extract(epoch FROM e.started_at - :startedAt) * 1000000000 / :stepNs)
                                   AS bigint) AS step) x
                 WHERE e.project_id = :projectId AND e.request_id = :run
                 GROUP BY t.fingerprint_id, e.code_location_id, x.step
                WINDOW same AS (PARTITION BY t.fingerprint_id, e.code_location_id))
            SELECT q.fingerprint_id, q.code_location_id, t.normalized_sql, l.class_name, l.method_name, l.line_number,
                   q.executions, q.duration_ns, q.rows_read, q.counted, q.start_ns, q.end_ns
              FROM q
              JOIN statement_text t ON t.id = q.text_id
            """ + PLACE + " ORDER BY q.first_ns, q.first_id, q.step";

    private final NamedParameterJdbcTemplate jdbc;

    public RunQueryReads(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Id of the endpoint with exactly this name; empty when the project has none. */
    public Optional<Long> endpointId(long projectId, String name) {
        return jdbc.queryForList("SELECT id FROM endpoint WHERE project_id = :projectId AND name = :name",
                new MapSqlParameterSource("projectId", projectId).addValue("name", name), Long.class).stream()
                .findFirst();
    }

    /** The newest runs since {@code from}, at most {@code limit}, the last one first. */
    public List<Run> newest(long endpointId, Instant from, String source, int limit) {
        return jdbc.query(NEWEST, new MapSqlParameterSource("endpointId", endpointId)
                .addValue("from", Timestamp.from(from)).addValue("source", source).addValue("limit", limit),
                RunQueryReads::run);
    }

    /** The longest measured run that started from {@code from} on and before {@code to}. */
    public Optional<Run> slowest(long endpointId, Instant from, Instant to, String source) {
        return jdbc.query(SLOWEST, new MapSqlParameterSource("endpointId", endpointId)
                .addValue("from", Timestamp.from(from)).addValue("to", Timestamp.from(to)).addValue("source", source),
                RunQueryReads::run).stream().findFirst();
    }

    /** Start of the hour with the longest measured run since {@code from}. */
    public Optional<Instant> slowestHour(long projectId, long endpointId, Instant from, String source) {
        return jdbc.query(SLOWEST_HOUR, new MapSqlParameterSource("projectId", projectId)
                .addValue("endpointId", endpointId).addValue("from", Timestamp.from(from)).addValue("source", source),
                (rs, row) -> rs.getTimestamp("hour").toInstant()).stream().findFirst();
    }

    /** Totals of every query over the given runs, in the order in which a run executes them. */
    public List<QuerySums> totals(long projectId, List<String> runs) {
        return jdbc.query(AVERAGE, new MapSqlParameterSource("projectId", projectId).addValue("runs", runs),
                (rs, row) -> new QuerySums(rs.getString("normalized_sql"), place(rs), rs.getLong("runs"),
                        rs.getLong("executions"), rs.getLong("duration_ns"),
                        rs.getObject("rows_read") == null ? null : rs.getDouble("rows_read")));
    }

    /** Executions of one run, query by query in the order of their first execution, then by time. */
    public List<Executions> ofRun(long projectId, Run run, long stepNs) {
        return jdbc.query(OF_RUN, new MapSqlParameterSource("projectId", projectId).addValue("run", run.id())
                        .addValue("startedAt", Timestamp.from(run.startedAt())).addValue("stepNs", stepNs),
                (rs, row) -> new Executions(rs.getLong("fingerprint_id") + ":" + rs.getLong("code_location_id"),
                        rs.getString("normalized_sql"), place(rs), rs.getLong("executions"),
                        rs.getLong("duration_ns"), rs.getLong("rows_read"), rs.getLong("counted"),
                        rs.getLong("start_ns"), rs.getLong("end_ns")));
    }

    private static Run run(ResultSet rs, int row) throws SQLException {
        return new Run(rs.getString("request_id"), rs.getTimestamp("started_at").toInstant(),
                rs.getObject("duration_ns", Long.class), rs.getLong("database_ns"), rs.getLong("statement_count"));
    }

    /** {@code OwnerController.showOwner:171}; the line is left out when it is unknown. */
    private static String place(ResultSet rs) throws SQLException {
        String type = rs.getString("class_name");
        if (type == null) {
            return null;
        }
        int line = rs.getInt("line_number");
        return type.substring(type.lastIndexOf('.') + 1) + "." + rs.getString("method_name")
                + (line > 0 ? ":" + line : "");
    }

    /** One request or run of background work; {@code durationNs} is null when it was not measured. */
    public record Run(String id, Instant startedAt, Long durationNs, long databaseNs, long queries) {
    }

    /**
     * One query over several runs.
     *
     * @param runs     runs that executed it
     * @param rowsRead mean rows of one execution; null when they were not counted
     */
    public record QuerySums(String sql, String place, long runs, long executions, long durationNs, Double rowsRead) {
    }

    /**
     * Executions of one query that started close together.
     *
     * @param query   the same for all rows of a query
     * @param counted executions whose rows were counted
     * @param startNs start of the first one, from the start of the run
     * @param endNs   end of the last one
     */
    public record Executions(String query, String sql, String place, long executions, long durationNs, long rowsRead,
            long counted, long startNs, long endNs) {
    }
}
