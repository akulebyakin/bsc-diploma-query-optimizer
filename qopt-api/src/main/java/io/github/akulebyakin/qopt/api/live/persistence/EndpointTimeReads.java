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
 * Request times per endpoint (ADR 0076) from the tables {@code qopt-ingest} writes: {@code request_event} (one row per
 * request) for short periods and its hourly totals {@code endpoint_hourly} for long ones, so that "all time" reads a
 * few rows per hour. Both are read as the same columns; times of requests that were not measured are 0 in bucket -1.
 */
@Repository
public class EndpointTimeReads {

    private static final String REQUESTS = """
            SELECT started_at AS at, endpoint_id, duration_bucket(duration_ns) AS bucket, 1 AS requests,
                   coalesce(duration_ns, 0) AS duration_ns, database_ns, statement_count,
                   duration_ns AS min_duration_ns, duration_ns AS max_duration_ns
              FROM request_event
             WHERE project_id = :projectId AND started_at >= :from
               AND (CAST(:source AS varchar) IS NULL OR source = :source)
            """;

    private static final String HOURLY = """
            SELECT hour AS at, endpoint_id, duration_bucket AS bucket, requests, duration_ns, database_ns,
                   statement_count, min_duration_ns, max_duration_ns
              FROM endpoint_hourly
             WHERE project_id = :projectId AND hour >= :from
               AND (CAST(:source AS varchar) IS NULL OR source = :source)
            """;

    private static final String SUMS = """
            sum(t.requests) AS requests, sum(t.duration_ns) AS duration_ns, sum(t.database_ns) AS database_ns,
            sum(t.statement_count) AS statements, min(t.min_duration_ns) AS min_duration_ns,
            max(t.max_duration_ns) AS max_duration_ns
            """;

    private static final String BY_ENDPOINT = "SELECT en.name, t.bucket, " + SUMS + """
              FROM (:rows) t
              JOIN endpoint en ON en.id = t.endpoint_id
             WHERE CAST(:endpoint AS varchar) IS NULL OR en.name = :endpoint
             GROUP BY en.name, t.bucket
             ORDER BY en.name, t.bucket
            """;

    private static final String BY_TIME = "SELECT x.step, t.bucket = -1 AS unmeasured, " + SUMS + """
              FROM (:rows) t
              JOIN endpoint en ON en.id = t.endpoint_id
             CROSS JOIN LATERAL (SELECT least(CAST(floor(extract(epoch FROM t.at - :from) / :stepSeconds) AS integer),
                                              :steps - 1) AS step) x
             WHERE CAST(:endpoint AS varchar) IS NULL OR en.name = :endpoint
             GROUP BY x.step, t.bucket = -1
             ORDER BY x.step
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

    /** Totals per endpoint and duration bucket, by endpoint name, then bucket. */
    public List<EndpointBucket> byEndpoint(Range range) {
        return jdbc.query(sql(BY_ENDPOINT, range), parameters(range),
                (rs, row) -> new EndpointBucket(rs.getString("name"), rs.getInt("bucket"), sums(rs)));
    }

    /** Totals per step of {@code stepSeconds} from the start of the range on; steps without requests are left out. */
    public List<StepSums> byTime(Range range, long stepSeconds, int steps) {
        return jdbc.query(sql(BY_TIME, range),
                parameters(range).addValue("stepSeconds", stepSeconds).addValue("steps", steps),
                (rs, row) -> new StepSums(rs.getInt("step"), !rs.getBoolean("unmeasured"), sums(rs)));
    }

    /** The statement over the table that the range reads; both texts are constants of this class. */
    private static String sql(String statement, Range range) {
        return statement.replace(":rows", range.hourly() ? HOURLY : REQUESTS);
    }

    private static MapSqlParameterSource parameters(Range range) {
        return new MapSqlParameterSource("projectId", range.projectId())
                .addValue("from", Timestamp.from(range.from()))
                .addValue("source", range.source())
                .addValue("endpoint", range.endpoint());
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
     * @param endpoint only this endpoint; {@code null} = all
     */
    public record Range(long projectId, Instant from, boolean hourly, String source, String endpoint) {
    }

    /** Totals of requests; the shortest and the longest request are 0 when they were not measured. */
    public record Sums(long requests, long durationNs, long databaseNs, long statements, long minNs, long maxNs) {
    }

    /** Requests of an endpoint in one duration bucket; bucket -1 = not measured. */
    public record EndpointBucket(String endpoint, int bucket, Sums sums) {
    }

    /** Requests in one step of the series, measured and not measured ones apart. */
    public record StepSums(int step, boolean measured, Sums sums) {
    }
}
