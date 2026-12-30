package io.github.akulebyakin.qopt.api.live.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Request times per endpoint (ADR 0076) from the tables {@code qopt-ingest} writes: {@code request_event} (one row per
 * request) for short periods and its hourly totals {@code endpoint_hourly} for long ones, so that "all time" reads a
 * few rows per hour. Both are read as the same columns; times of requests that were not measured are 0 in bucket -1.
 */
@Repository
public class EndpointTimeReads {

    private static final String REQUESTS = """
            SELECT started_at AS at, endpoint_id, duration_bucket(duration_ns) AS bucket, 1 AS requests,
                   coalesce(duration_ns, 0) AS duration_ns, database_ns, statement_count,
                   duration_ns AS min_duration_ns, duration_ns AS max_duration_ns,
                   CASE WHEN failed IS NULL THEN 0 ELSE 1 END AS outcomes, CASE WHEN failed THEN 1 ELSE 0 END AS failed
              FROM request_event
             WHERE project_id = :projectId AND started_at >= :from
               AND (CAST(:source AS varchar) IS NULL OR source = :source)
            """;

    private static final String HOURLY = """
            SELECT hour AS at, endpoint_id, duration_bucket AS bucket, requests, duration_ns, database_ns,
                   statement_count, min_duration_ns, max_duration_ns, outcomes, failed
              FROM endpoint_hourly
             WHERE project_id = :projectId AND hour >= :from
               AND (CAST(:source AS varchar) IS NULL OR source = :source)
            """;

    private static final String SUMS = """
            sum(t.requests) AS requests, sum(t.duration_ns) AS duration_ns, sum(t.database_ns) AS database_ns,
            sum(t.statement_count) AS statements, min(t.min_duration_ns) AS min_duration_ns,
            max(t.max_duration_ns) AS max_duration_ns
            """;

    private static final String BY_ENDPOINT = "SELECT en.name, t.bucket, sum(t.outcomes) AS outcomes,"
            + " sum(t.failed) AS failed, " + SUMS + """
              FROM (:rows) t
              JOIN endpoint en ON en.id = t.endpoint_id
             WHERE (CAST(:endpoint AS varchar) IS NULL OR en.name = :endpoint)
               AND (CAST(:kind AS varchar) IS NULL OR en.kind = :kind)
             GROUP BY en.name, t.bucket
             ORDER BY en.name, t.bucket
            """;

    private static final String BY_TIME = "SELECT x.step, t.bucket, " + SUMS + """
              FROM (:rows) t
              JOIN endpoint en ON en.id = t.endpoint_id
             CROSS JOIN LATERAL (SELECT least(CAST(floor(extract(epoch FROM t.at - :from) / :stepSeconds) AS integer),
                                              :steps - 1) AS step) x
             WHERE (CAST(:endpoint AS varchar) IS NULL OR en.name = :endpoint)
               AND (CAST(:kind AS varchar) IS NULL OR en.kind = :kind)
             GROUP BY x.step, t.bucket
             ORDER BY x.step, t.bucket
            """;

    /** Database time per run of the last day against the week before, and whether the endpoint is new (ADR 0086). */
    private static final String HISTORY = """
            SELECT en.name,
                   coalesce(sum(h.requests) FILTER (WHERE h.hour >= :day), 0) AS requests,
                   coalesce(sum(h.database_ns) FILTER (WHERE h.hour >= :day), 0) AS database_ns,
                   coalesce(sum(h.requests) FILTER (WHERE h.hour < :day), 0) AS requests_before,
                   coalesce(sum(h.database_ns) FILTER (WHERE h.hour < :day), 0) AS database_ns_before,
                   NOT EXISTS (SELECT 1 FROM request_event r
                                WHERE r.endpoint_id = en.id AND r.started_at < :week) AS is_new
              FROM endpoint_hourly h
              JOIN endpoint en ON en.id = h.endpoint_id
             WHERE h.project_id = :projectId AND h.hour >= :week
               AND (CAST(:source AS varchar) IS NULL OR h.source = :source)
             GROUP BY en.id, en.name
            """;

    /** From the index on endpoint and start time, one row per endpoint. */
    private static final String LAST = """
            SELECT en.name, l.started_at
              FROM endpoint en
             CROSS JOIN LATERAL (
                   SELECT r.started_at
                     FROM request_event r
                    WHERE r.endpoint_id = en.id AND (CAST(:source AS varchar) IS NULL OR r.source = :source)
                    ORDER BY r.started_at DESC
                    LIMIT 1) l
             WHERE en.project_id = :projectId
            """;

    private static final String FIRST = "SELECT min(started_at) FROM request_event WHERE project_id = :projectId";

    private final NamedParameterJdbcTemplate jdbc;

    public EndpointTimeReads(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Start of the earliest request of the project; empty before the first. */
    public Optional<Instant> firstRequestAt(long projectId) {
        Timestamp first = jdbc.queryForObject(FIRST, new MapSqlParameterSource("projectId", projectId),
                Timestamp.class);
        return Optional.ofNullable(first).map(Timestamp::toInstant);
    }

    /** Start of the newest request of every endpoint that has one. */
    public Map<String, Instant> lastRequests(long projectId, String source) {
        Map<String, Instant> last = new HashMap<>();
        jdbc.query(LAST, new MapSqlParameterSource("projectId", projectId).addValue("source", source),
                (RowCallbackHandler) rs -> last.put(rs.getString("name"), rs.getTimestamp("started_at").toInstant()));
        return last;
    }

    /** Totals per endpoint and duration bucket, by endpoint name, then bucket. */
    public List<EndpointBucket> byEndpoint(Range range) {
        return jdbc.query(sql(BY_ENDPOINT, range), parameters(range),
                (rs, row) -> new EndpointBucket(rs.getString("name"), rs.getInt("bucket"), sums(rs),
                        rs.getLong("outcomes"), rs.getLong("failed")));
    }

    /**
     * Totals per step of {@code stepSeconds} from the start of the range on and duration bucket, in this order; steps
     * without requests are left out.
     */
    public List<StepSums> byTime(Range range, long stepSeconds, int steps) {
        return jdbc.query(sql(BY_TIME, range),
                parameters(range).addValue("stepSeconds", stepSeconds).addValue("steps", steps),
                (rs, row) -> new StepSums(rs.getInt("step"), rs.getInt("bucket"), sums(rs)));
    }

    /** The last {@code day} and the time from {@code week} to it, per endpoint that ran since {@code week}. */
    public List<History> history(long projectId, String source, Instant day, Instant week) {
        return jdbc.query(HISTORY, new MapSqlParameterSource("projectId", projectId).addValue("source", source)
                        .addValue("day", Timestamp.from(day)).addValue("week", Timestamp.from(week)),
                (rs, row) -> new History(rs.getString("name"), rs.getLong("requests"), rs.getLong("database_ns"),
                        rs.getLong("requests_before"), rs.getLong("database_ns_before"), rs.getBoolean("is_new")));
    }

    /** The statement over the table that the range reads; both texts are constants of this class. */
    private static String sql(String statement, Range range) {
        return statement.replace(":rows", range.hourly() ? HOURLY : REQUESTS);
    }

    private static MapSqlParameterSource parameters(Range range) {
        return new MapSqlParameterSource("projectId", range.projectId())
                .addValue("from", Timestamp.from(range.from()))
                .addValue("source", range.source())
                .addValue("endpoint", range.endpoint())
                .addValue("kind", range.kind());
    }

    private static Sums sums(ResultSet rs) throws SQLException {
        return new Sums(rs.getLong("requests"), rs.getLong("duration_ns"), rs.getLong("database_ns"),
                rs.getLong("statements"), rs.getLong("min_duration_ns"), rs.getLong("max_duration_ns"));
    }

    /**
     * What to read.
     *
     * @param hourly   true = hourly totals, false = single requests
     * @param source   {@code APPLICATION} or {@code TESTS}; {@code null} = both
     * @param kind     name of an {@code EndpointKind}; {@code null} = all
     * @param endpoint only this endpoint; {@code null} = all
     */
    public record Range(long projectId, Instant from, boolean hourly, String source, String kind, String endpoint) {
    }

    /** Totals of requests; the shortest and the longest request are 0 when they were not measured. */
    public record Sums(long requests, long durationNs, long databaseNs, long statements, long minNs, long maxNs) {
    }

    /** Requests and database time of an endpoint in the last day and before it; new = no request before the week. */
    public record History(String endpoint, long requests, long databaseNs, long requestsBefore, long databaseNsBefore,
            boolean isNew) {
    }

    /** Requests of an endpoint in one duration bucket; bucket -1 = not measured. How {@code outcomes} ended is known. */
    public record EndpointBucket(String endpoint, int bucket, Sums sums, long outcomes, long failed) {
    }

    /** Requests in one step of the series and one duration bucket; bucket -1 = not measured. */
    public record StepSums(int step, int bucket, Sums sums) {
    }
}
