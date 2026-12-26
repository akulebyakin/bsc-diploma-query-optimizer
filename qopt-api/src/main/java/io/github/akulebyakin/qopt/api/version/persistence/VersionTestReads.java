package io.github.akulebyakin.qopt.api.version.persistence;

import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Results of version tests (ADR 0091) from {@code version_test}, which {@code qopt-ingest} writes. */
@Repository
public class VersionTestReads {

    private static final String PAIRS = """
            SELECT before_version, after_version, count(DISTINCT (measure, scenario)) AS scenarios,
                   max(tested_at) AS last_at
              FROM version_test
             WHERE project_id = :projectId
             GROUP BY before_version, after_version
             ORDER BY last_at DESC, before_version, after_version
             LIMIT :newest
            """;

    private static final String NEWEST = """
            SELECT DISTINCT ON (measure, scenario) id, measure, scenario, outcome, tested_at, changed_fingerprints,
                   report
              FROM version_test
             WHERE project_id = :projectId AND before_version = :before AND after_version = :after
             ORDER BY measure, scenario, tested_at DESC, id DESC
            """;

    private static final String NOT_TESTED = """
            WITH test AS (""" + NEWEST + """
            ), changed AS (
                SELECT st.id
                  FROM statement_text st
                  JOIN query_fingerprint qf ON qf.id = st.fingerprint_id
                 WHERE qf.project_id = :projectId
                   AND qf.fingerprint IN (SELECT unnest(changed_fingerprints) FROM test)),
            work AS (
                SELECT DISTINCT endpoint_id FROM statement_event WHERE statement_text_id IN (SELECT id FROM changed))
            SELECT en.name
              FROM work
              JOIN endpoint en ON en.id = work.endpoint_id
             WHERE en.name NOT IN (SELECT measure FROM test)
             ORDER BY en.name
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final JsonMapper json;

    public VersionTestReads(NamedParameterJdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Pairs of versions with tests, the last tested first. */
    public List<TestedPair> pairs(long projectId, int newest) {
        return jdbc.query(PAIRS, new MapSqlParameterSource("projectId", projectId).addValue("newest", newest),
                (rs, row) -> new TestedPair(rs.getString("before_version"), rs.getString("after_version"),
                        rs.getLong("scenarios"), rs.getTimestamp("last_at").toInstant()));
    }

    /** The newest test of each scenario of the two versions. */
    public List<StoredTest> tests(long projectId, String before, String after) {
        return jdbc.query(NEWEST, versions(projectId, before, after),
                (rs, row) -> new StoredTest(rs.getString("scenario"), rs.getString("measure"),
                        rs.getString("outcome"), rs.getTimestamp("tested_at").toInstant(),
                        json.readValue(rs.getString("report"), Report.class)));
    }

    /** Recorded work that sent a statement which the tested scenarios changed, without the tested work itself. */
    public List<String> notTested(long projectId, String before, String after) {
        return jdbc.queryForList(NOT_TESTED, versions(projectId, before, after), String.class);
    }

    private static MapSqlParameterSource versions(long projectId, String before, String after) {
        return new MapSqlParameterSource("projectId", projectId).addValue("before", before).addValue("after", after);
    }

    /** Two versions and the number of scenarios they were tested with. */
    public record TestedPair(String before, String after, long scenarios, Instant lastTestedAt) {
    }

    /** One test; {@code scenario} is {@code null} when it has no name. */
    public record StoredTest(String scenario, String measure, String outcome, Instant testedAt, Report report) {
    }

    /** The part of the stored {@code VersionTestReport} that the API returns. */
    public record Report(TimeRange time, List<String> differentFields, List<String> notCompared, Figures before,
            Figures after, List<ChangedStatement> changedStatements) {
    }

    /** Time after / before with its interval. */
    public record TimeRange(double ratio, double ciLower, double ciUpper) {
    }

    /** One version in the test; {@code rowsReadPerRun} is {@code null} when rows were not counted. */
    public record Figures(int runs, double statementsPerRun, double databaseMs, double responseMs,
            Double rowsReadPerRun) {
    }

    /** A statement that one version sends more often than the other. */
    public record ChangedStatement(String sql, long before, long after) {
    }
}
