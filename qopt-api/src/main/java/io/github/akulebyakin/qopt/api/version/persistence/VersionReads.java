package io.github.akulebyakin.qopt.api.version.persistence;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Runs of the versions of an application (ADR 0090) from {@code request_event}, which {@code qopt-ingest} writes. */
@Repository
public class VersionReads {

    private static final String VERSIONS = """
            SELECT app_version, source, count(*) AS runs, min(started_at) AS first_at, max(started_at) AS last_at
              FROM request_event
             WHERE project_id = :projectId AND app_version IS NOT NULL
             GROUP BY app_version, source
             ORDER BY last_at DESC, app_version, source
            """;

    private static final String WORKS = """
            WITH run AS (
                SELECT endpoint_id, app_version, duration_ns, database_ns, statement_count, connection_ns,
                       row_number() OVER (PARTITION BY endpoint_id, app_version
                                          ORDER BY started_at DESC, request_id) AS age,
                       count(*) OVER (PARTITION BY endpoint_id, app_version) AS runs
                  FROM request_event
                 WHERE project_id = :projectId AND source = :source AND app_version IN (:versions))
            SELECT en.name, run.app_version, max(run.runs) AS runs, avg(run.statement_count) AS statements,
                   percentile_cont(0.5) WITHIN GROUP (ORDER BY run.database_ns) AS database_ns,
                   percentile_cont(0.5) WITHIN GROUP (ORDER BY run.duration_ns) AS response_ns,
                   percentile_cont(0.5) WITHIN GROUP (ORDER BY coalesce(run.connection_ns, 0)) AS held_ns,
                   max(run.connection_ns) AS held_max_ns,
                   array_agg(run.database_ns) AS database_times,
                   array_agg(run.duration_ns) FILTER (WHERE run.duration_ns IS NOT NULL) AS response_times
              FROM run
              JOIN endpoint en ON en.id = run.endpoint_id
             WHERE run.age <= :newest
             GROUP BY en.name, run.app_version
             ORDER BY en.name, run.app_version
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public VersionReads(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Every version of the project with runs, apart for normal runs and tests; the last one used first. */
    public List<VersionRuns> versions(long projectId) {
        return jdbc.query(VERSIONS, new MapSqlParameterSource("projectId", projectId),
                (rs, row) -> new VersionRuns(rs.getString("app_version"), rs.getString("source"), rs.getLong("runs"),
                        rs.getTimestamp("first_at").toInstant(), rs.getTimestamp("last_at").toInstant()));
    }

    /** The newest runs, at most {@code newest} of each endpoint and version, by endpoint name. */
    public List<WorkRuns> works(long projectId, String source, List<String> versions, int newest) {
        return jdbc.query(WORKS, new MapSqlParameterSource("projectId", projectId).addValue("source", source)
                        .addValue("versions", versions).addValue("newest", newest),
                (rs, row) -> new WorkRuns(rs.getString("name"), rs.getString("app_version"), rs.getLong("runs"),
                        rs.getDouble("statements"), rs.getDouble("database_ns"),
                        rs.getObject("response_ns", Double.class), rs.getDouble("held_ns"),
                        rs.getObject("held_max_ns", Long.class), times(rs, "database_times"),
                        times(rs, "response_times")));
    }

    private static double[] times(ResultSet rs, String column) throws SQLException {
        Array array = rs.getArray(column);
        return array == null ? new double[0]
                : Arrays.stream((Long[]) array.getArray()).mapToDouble(Long::doubleValue).toArray();
    }

    /** Runs of one version and source. */
    public record VersionRuns(String version, String source, long runs, Instant firstRunAt, Instant lastRunAt) {
    }

    /**
     * Runs of one endpoint in one version.
     *
     * @param runs          all runs; the other figures are over the newest ones
     * @param statements    mean number of statements of a run
     * @param databaseNs    median time in the database
     * @param responseNs    median time of a whole run; {@code null} when none was measured
     * @param heldNs        median time a run kept a connection; 0 below 0.1 s, which the collector does not report
     * @param heldMaxNs     longest of these times; {@code null} when no run kept it that long
     * @param databaseTimes time in the database of each run
     * @param responseTimes time of each measured run
     */
    public record WorkRuns(String name, String version, long runs, double statements, double databaseNs,
            Double responseNs, double heldNs, Long heldMaxNs, double[] databaseTimes, double[] responseTimes) {
    }
}
