package io.github.akulebyakin.qopt.api.live.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Figures per query (ADR 0112) from the tables {@code qopt-ingest} writes: {@code statement_event} for the last minutes
 * and its hourly totals {@code query_hourly} for longer periods. Both are read as the same columns.
 */
@Repository
public class QueryStatisticsReads {

    private static final String STATEMENTS = """
            SELECT s.started_at AS at, t.fingerprint_id, s.endpoint_id, s.code_location_id,
                   duration_bucket(s.duration_ns) AS bucket, 1 AS executions,
                   CASE WHEN s.success THEN 0 ELSE 1 END AS failed, s.duration_ns,
                   s.duration_ns AS min_duration_ns, s.duration_ns AS max_duration_ns,
                   coalesce(s.rows_read, 0) AS rows_read, CASE WHEN s.rows_read IS NULL THEN 0 ELSE 1 END AS rows_counted
              FROM statement_event s
              JOIN statement_text t ON t.id = s.statement_text_id
              JOIN ingest_batch b ON b.id = s.batch_id
             WHERE s.project_id = :projectId AND s.started_at >= :from
               AND (CAST(:source AS varchar) IS NULL OR b.source = :source)
            """;

    private static final String HOURLY = """
            SELECT hour AS at, fingerprint_id, endpoint_id, code_location_id, duration_bucket AS bucket, executions,
                   failed, duration_ns, min_duration_ns, max_duration_ns, rows_read, rows_counted
              FROM query_hourly
             WHERE project_id = :projectId AND hour >= :from
               AND (CAST(:source AS varchar) IS NULL OR source = :source)
            """;

    /** {@code QueryOrigin} of an endpoint, from its kind and the first word of its name. */
    private static final String ORIGIN = """
            CASE WHEN en.kind = 'HTTP' THEN 'HTTP'
                 WHEN en.kind = 'ACTIVITY' THEN 'TEMPORAL'
                 WHEN en.kind = 'LISTENER' THEN split_part(en.name, ' ', 1)
                 WHEN en.kind IS NULL THEN 'OTHER'
                 ELSE en.kind END""";

    private static final String BY_TIME = """
            SELECT o.origin, x.step, sum(o.executions) AS executions, sum(o.failed) AS failed,
                   sum(o.duration_ns) AS duration_ns
              FROM (SELECT t.*, :origin AS origin FROM (:rows) t LEFT JOIN endpoint en ON en.id = t.endpoint_id) o
             CROSS JOIN LATERAL (SELECT least(CAST(floor(extract(epoch FROM o.at - :from) / :stepSeconds) AS integer),
                                              :steps - 1) AS step) x
             GROUP BY o.origin, x.step
             ORDER BY o.origin, x.step
            """;

    private static final String REQUEST_OUTCOMES = """
            SELECT endpoint_id, 1 AS outcomes, CASE WHEN failed THEN 1 ELSE 0 END AS failed,
                   CASE WHEN attempt > 1 THEN 1 ELSE 0 END AS retried,
                   CASE WHEN waited_ns IS NULL THEN 0 ELSE 1 END AS waits, coalesce(waited_ns, 0) AS waited_ns
              FROM request_event
             WHERE project_id = :projectId AND started_at >= :from AND failed IS NOT NULL
               AND (CAST(:source AS varchar) IS NULL OR source = :source)
            """;

    private static final String HOURLY_OUTCOMES = """
            SELECT endpoint_id, outcomes, failed, retried, waits, waited_ns
              FROM endpoint_hourly
             WHERE project_id = :projectId AND hour >= :from AND outcomes > 0
               AND (CAST(:source AS varchar) IS NULL OR source = :source)
            """;

    private static final String OUTCOMES = """
            SELECT :origin AS origin, sum(t.outcomes) AS outcomes, sum(t.failed) AS failed, sum(t.retried) AS retried,
                   sum(t.waits) AS waits, sum(t.waited_ns) AS waited_ns
              FROM (:rows) t
              JOIN endpoint en ON en.id = t.endpoint_id
             GROUP BY 1
             ORDER BY 1
            """;

    private static final String QUEUES = """
            SELECT consumer_group, topic, messages, reported_at
              FROM kafka_lag
             WHERE project_id = :projectId AND reported_at >= :since
             ORDER BY messages DESC, consumer_group, topic
            """;

    private static final String SUMS = """
            sum(t.executions) AS executions, sum(t.failed) AS failed, sum(t.duration_ns) AS duration_ns,
            min(t.min_duration_ns) AS min_duration_ns, max(t.max_duration_ns) AS max_duration_ns
            """;

    private static final String BY_ENDPOINT = "SELECT :origin AS origin, en.name, t.bucket, " + SUMS + """
              FROM (:rows) t
              LEFT JOIN endpoint en ON en.id = t.endpoint_id
             GROUP BY 1, en.name, t.bucket
             ORDER BY 1, en.name, t.bucket
            """;

    /** One row per query and duration bucket for the first {@code limit} queries. */
    private static final String QUERIES = "WITH b AS MATERIALIZED (SELECT t.fingerprint_id, t.endpoint_id,"
            + " t.code_location_id, t.bucket, sum(t.rows_read) AS rows_read, sum(t.rows_counted) AS rows_counted, "
            + SUMS + """
                  FROM (:rows) t
                  LEFT JOIN endpoint en ON en.id = t.endpoint_id
                 WHERE (CAST(:wantedOrigin AS varchar) IS NULL OR :origin = :wantedOrigin)
                   AND (CAST(:endpoint AS varchar) IS NULL OR en.name = :endpoint)
                 GROUP BY t.fingerprint_id, t.endpoint_id, t.code_location_id, t.bucket),
            q AS (
                SELECT fingerprint_id, endpoint_id, code_location_id, count(*) OVER () AS queries,
                       row_number() OVER (ORDER BY :order DESC, fingerprint_id, endpoint_id, code_location_id) AS place
                  FROM b
                 GROUP BY fingerprint_id, endpoint_id, code_location_id)
            SELECT q.place, q.queries, q.fingerprint_id, q.endpoint_id, x.normalized_sql, :origin AS origin, en.name,
                   l.class_name, l.method_name, l.line_number, b.bucket, b.executions, b.failed, b.duration_ns,
                   b.min_duration_ns, b.max_duration_ns, b.rows_read, b.rows_counted
              FROM q
              JOIN b ON b.fingerprint_id = q.fingerprint_id AND b.endpoint_id IS NOT DISTINCT FROM q.endpoint_id
                    AND b.code_location_id IS NOT DISTINCT FROM q.code_location_id
             CROSS JOIN LATERAL (SELECT normalized_sql FROM statement_text WHERE fingerprint_id = q.fingerprint_id
                                  ORDER BY id LIMIT 1) x
              LEFT JOIN endpoint en ON en.id = q.endpoint_id
              LEFT JOIN code_location l ON l.id = q.code_location_id
             WHERE q.place <= :limit
             ORDER BY q.place, b.bucket
            """;

    private static final String OF_ORIGIN = """
              FROM statement_event s
              JOIN statement_text t ON t.id = s.statement_text_id
              JOIN ingest_batch b ON b.id = s.batch_id
              LEFT JOIN endpoint en ON en.id = s.endpoint_id
             WHERE s.project_id = :projectId AND s.started_at >= :from AND s.started_at <= :to
               AND (CAST(:source AS varchar) IS NULL OR b.source = :source)
               AND (CAST(:wantedOrigin AS varchar) IS NULL OR :origin = :wantedOrigin)
            """;

    /**
     * Single executions of a short time. Of many, the 100 that failed or took longest and a sample of the others; the
     * step of the sample is a power of two, so that the next answer picks the same ones.
     */
    private static final String LATEST = "WITH w AS MATERIALIZED (SELECT s.id, s.started_at, s.duration_ns, s.success,"
            + " t.normalized_sql, en.name, :origin AS origin, count(*) OVER () AS executions,"
            + " row_number() OVER (ORDER BY s.success, s.duration_ns DESC, s.id) AS place " + OF_ORIGIN + """
            )
            SELECT *
              FROM w
             WHERE place <= 100
                OR id % CAST(power(2, greatest(0, ceil(log(2, executions / 400.0)))) AS bigint) = 0
             ORDER BY started_at, id
            """;

    private static final String LAST_HOUR = """
            SELECT max(t.hour)
              FROM query_hourly t
              LEFT JOIN endpoint en ON en.id = t.endpoint_id
             WHERE t.project_id = :projectId
               AND (CAST(:source AS varchar) IS NULL OR t.source = :source)
               AND (CAST(:wantedOrigin AS varchar) IS NULL OR :origin = :wantedOrigin)
            """;

    /** Open problems that are about one query, not about the whole request or an index that nothing needs. */
    private static final String PROBLEMS = """
            SELECT id, type, fingerprint_id, endpoint_id
              FROM problem
             WHERE project_id = :projectId AND status = 'OPEN' AND fingerprint_id IN (:fingerprints)
               AND type NOT IN ('CHATTY_REQUEST', 'HELD_CONNECTION', 'OPEN_SESSION_IN_VIEW', 'DUPLICATE_INDEX')
             ORDER BY id
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public QueryStatisticsReads(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Start of the hour of the earliest statement of the project; empty before the first. */
    public Optional<Instant> firstHour(long projectId) {
        return Optional.ofNullable(jdbc.queryForObject("SELECT min(hour) FROM query_hourly WHERE project_id = :projectId",
                new MapSqlParameterSource("projectId", projectId), Timestamp.class)).map(Timestamp::toInstant);
    }

    /** Executions per origin and step of {@code stepSeconds} from the start of the range on, in this order. */
    public List<StepSums> byTime(Range range, long stepSeconds, int steps) {
        return jdbc.query(sql(BY_TIME, range),
                parameters(range).addValue("stepSeconds", stepSeconds).addValue("steps", steps),
                (rs, row) -> new StepSums(rs.getString("origin"), rs.getInt("step"), rs.getLong("executions"),
                        rs.getLong("failed"), rs.getLong("duration_ns")));
    }

    /** How the requests and runs of each origin ended, for those that the collector said it of (ADR 0113). */
    public List<Outcomes> outcomes(Range range) {
        return jdbc.query(OUTCOMES.replace(":rows", range.hourly() ? HOURLY_OUTCOMES : REQUEST_OUTCOMES)
                        .replace(":origin", ORIGIN), parameters(range),
                (rs, row) -> new Outcomes(rs.getString("origin"), rs.getLong("outcomes"), rs.getLong("failed"),
                        rs.getLong("retried"), rs.getLong("waits"), rs.getLong("waited_ns")));
    }

    /** Kafka topics whose lag was reported since then, the longest first. */
    public List<Queue> queues(long projectId, Instant since) {
        return jdbc.query(QUEUES, new MapSqlParameterSource("projectId", projectId)
                        .addValue("since", Timestamp.from(since)),
                (rs, row) -> new Queue(rs.getString("consumer_group"), rs.getString("topic"), rs.getLong("messages"),
                        rs.getTimestamp("reported_at").toInstant()));
    }

    /** Executions per origin, endpoint and duration bucket, in this order. */
    public List<EndpointBucket> byEndpoint(Range range) {
        return jdbc.query(sql(BY_ENDPOINT, range), parameters(range),
                (rs, row) -> new EndpointBucket(rs.getString("origin"), rs.getString("name"), sums(rs)));
    }

    /**
     * The first queries, one row per duration bucket.
     *
     * @param origin   name of a {@code QueryOrigin}; {@code null} = all
     * @param endpoint only this endpoint; {@code null} = all
     */
    public List<QueryBucket> queries(Range range, String origin, String endpoint, Order order, int limit) {
        return jdbc.query(sql(QUERIES, range).replace(":order", order.sql),
                parameters(range).addValue("wantedOrigin", origin).addValue("endpoint", endpoint)
                        .addValue("limit", limit),
                (rs, row) -> new QueryBucket(rs.getInt("place"), rs.getLong("queries"), rs.getLong("fingerprint_id"),
                        rs.getObject("endpoint_id", Long.class), rs.getString("normalized_sql"), rs.getString("origin"),
                        rs.getString("name"), RunQueryReads.place(rs), sums(rs), rs.getLong("rows_read"),
                        rs.getLong("rows_counted")));
    }

    /** Executions that started from {@code from} to {@code to}, oldest first; at most about 500 of them. */
    public List<Execution> latest(long projectId, Instant from, Instant to, String source, String origin) {
        return jdbc.query(LATEST.replace(":origin", ORIGIN), latestParameters(projectId, source, origin)
                .addValue("from", Timestamp.from(from)).addValue("to", Timestamp.from(to)),
                (rs, row) -> new Execution(rs.getLong("id"), rs.getTimestamp("started_at").toInstant(),
                        rs.getLong("duration_ns"), !rs.getBoolean("success"), rs.getString("normalized_sql"),
                        rs.getString("origin"), rs.getString("name"), rs.getLong("executions")));
    }

    /** Start of the last execution; empty before the first. */
    public Optional<Instant> last(long projectId, String source, String origin) {
        MapSqlParameterSource parameters = latestParameters(projectId, source, origin);
        Timestamp hour = jdbc.queryForObject(LAST_HOUR.replace(":origin", ORIGIN), parameters, Timestamp.class);
        if (hour == null) {
            return Optional.empty();
        }
        parameters.addValue("from", hour).addValue("to", Timestamp.from(hour.toInstant().plus(1, ChronoUnit.HOURS)));
        return Optional.ofNullable(jdbc.queryForObject("SELECT max(s.started_at)"
                + OF_ORIGIN.replace(":origin", ORIGIN), parameters, Timestamp.class)).map(Timestamp::toInstant);
    }

    private static MapSqlParameterSource latestParameters(long projectId, String source, String origin) {
        return new MapSqlParameterSource("projectId", projectId).addValue("source", source)
                .addValue("wantedOrigin", origin);
    }

    /** Open problems of the queries, the oldest first. */
    public List<QueryProblem> problems(long projectId, List<Long> fingerprints) {
        return fingerprints.isEmpty() ? List.of()
                : jdbc.query(PROBLEMS, new MapSqlParameterSource("projectId", projectId)
                        .addValue("fingerprints", fingerprints),
                        (rs, row) -> new QueryProblem(rs.getLong("id"), rs.getString("type"),
                                rs.getLong("fingerprint_id"), rs.getObject("endpoint_id", Long.class)));
    }

    /** The statement over the table that the range reads; all texts are constants of this class. */
    private static String sql(String statement, Range range) {
        return statement.replace(":rows", range.hourly() ? HOURLY : STATEMENTS).replace(":origin", ORIGIN);
    }

    private static MapSqlParameterSource parameters(Range range) {
        return new MapSqlParameterSource("projectId", range.projectId())
                .addValue("from", Timestamp.from(range.from())).addValue("source", range.source());
    }

    private static Sums sums(ResultSet rs) throws SQLException {
        return new Sums(rs.getInt("bucket"), rs.getLong("executions"), rs.getLong("failed"), rs.getLong("duration_ns"),
                rs.getLong("min_duration_ns"), rs.getLong("max_duration_ns"));
    }

    /** What comes first. */
    public enum Order {
        TOTAL_TIME("sum(duration_ns)"),
        MEAN_TIME("sum(duration_ns) / sum(executions)"),
        EXECUTIONS("sum(executions)");

        private final String sql;

        Order(String sql) {
            this.sql = sql;
        }
    }

    /**
     * What to read.
     *
     * @param hourly true = hourly totals, false = single statements
     * @param source {@code APPLICATION} or {@code TESTS}; {@code null} = both
     */
    public record Range(long projectId, Instant from, boolean hourly, String source) {
    }

    /** Totals of the executions in one duration bucket. */
    public record Sums(int bucket, long executions, long failed, long durationNs, long minNs, long maxNs) {
    }

    /** Executions of one origin in one step of the series. */
    public record StepSums(String origin, int step, long executions, long failed, long durationNs) {
    }

    /** Requests and runs of one origin with a known outcome; the time in the task queue is known for {@code waits}. */
    public record Outcomes(String origin, long runs, long failed, long retried, long waits, long waitedNs) {
    }

    /** Messages of a Kafka topic that a consumer group has not read. */
    public record Queue(String group, String topic, long messages, Instant reportedAt) {
    }

    /** Executions of one endpoint in one duration bucket; {@code endpoint} is null outside any work. */
    public record EndpointBucket(String origin, String endpoint, Sums sums) {
    }

    /**
     * Executions of one query in one duration bucket.
     *
     * @param rank    place in the wanted order, from 1
     * @param queries how many queries the filter has
     */
    public record QueryBucket(int rank, long queries, long fingerprintId, Long endpointId, String sql, String origin,
            String endpoint, String place, Sums sums, long rowsRead, long rowsCounted) {
    }

    /**
     * One execution.
     *
     * @param executions how many the read time has in all
     */
    public record Execution(long id, Instant at, long durationNs, boolean failed, String sql, String origin,
            String endpoint, long executions) {
    }

    /** An open problem of a query at an endpoint. */
    public record QueryProblem(long id, String type, long fingerprintId, Long endpointId) {
    }
}
