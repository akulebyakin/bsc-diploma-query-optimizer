package io.github.akulebyakin.qopt.api.fixplan.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Statements on {@code fix_plan_item} (V41, ADR 0091). The load before and after a change is counted in
 * {@code statement_event}, from its index on the endpoint and the start time, over at most 24 hours of traffic.
 */
@Repository
public class FixPlanRows {

    /** Load of an endpoint, all statements and those of one fingerprint; {@link #load} fills in the two. */
    private static final String LOAD = """
            SELECT count(DISTINCT e.request_id) AS requests, count(*) AS statements,
                   count(*) FILTER (WHERE t.fingerprint_id = {fingerprint}) AS executions,
                   coalesce(sum(e.duration_ns) FILTER (WHERE t.fingerprint_id = {fingerprint}), 0) AS duration_ns
              FROM statement_event e
              JOIN statement_text t ON t.id = e.statement_text_id
             WHERE e.endpoint_id = {endpoint} AND e.request_id IS NOT NULL
            """;

    private static final String ADD = """
            INSERT INTO fix_plan_item (recommendation_id, project_id, added_by_user_id,
                                       before_requests, before_statements, before_executions, before_duration_ns)
            SELECT r.id, r.project_id, CAST(:user AS bigint), l.requests, l.statements, l.executions, l.duration_ns
              FROM recommendation r
              JOIN problem p ON p.id = r.problem_id
              CROSS JOIN LATERAL (
            """ + load("p.fingerprint_id", "p.endpoint_id") + """
                 AND e.started_at >= (SELECT max(n.started_at) FROM statement_event n
                                       WHERE n.endpoint_id = p.endpoint_id) - interval '24 hours') l
             WHERE r.id = :suggestion AND r.project_id = :project
            ON CONFLICT DO NOTHING
            """;

    private static final String ROWS = """
            SELECT i.*, p.endpoint_id, p.fingerprint_id, v.endpoint, v.class_name, v.method_name, v.line_number,
                   v.statement_sql,
                   (SELECT min(m.received_at) FROM mapping_report m
                     WHERE m.project_id = i.project_id AND m.received_at > i.code_changed_at) AS restarted_at
              FROM fix_plan_item i
              JOIN recommendation r ON r.id = i.recommendation_id
              JOIN problem p ON p.id = r.problem_id
              JOIN v_problem_list v ON v.problem_id = p.id
             WHERE i.project_id = :project
             ORDER BY i.added_at, i.recommendation_id
            """;

    private static final String AFTER = load(":fingerprint", ":endpoint") + """
               AND e.started_at >= greatest(CAST(:since AS timestamptz),
                                            (SELECT max(n.started_at) FROM statement_event n
                                              WHERE n.endpoint_id = :endpoint) - interval '24 hours')
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public FixPlanRows(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The plan of a project, oldest entry first. */
    public List<FixPlanRow> rows(long projectId) {
        return jdbc.query(ROWS, Map.of("project", projectId), (rs, n) -> row(rs));
    }

    /** Adds a suggestion of the project with the load of its endpoint now; does nothing when it is in the plan. */
    public void add(long projectId, long suggestionId, Long userId) {
        jdbc.update(ADD, new MapSqlParameterSource().addValue("project", projectId)
                .addValue("suggestion", suggestionId).addValue("user", userId));
    }

    public void remove(long projectId, long suggestionId) {
        jdbc.update("DELETE FROM fix_plan_item WHERE project_id = :project AND recommendation_id = :suggestion",
                Map.of("project", projectId, "suggestion", suggestionId));
    }

    public void codeChanged(long projectId, Collection<Long> suggestionIds, Long userId, Instant at) {
        jdbc.update("""
                UPDATE fix_plan_item SET code_changed_at = :at, code_changed_by_user_id = CAST(:user AS bigint)
                 WHERE project_id = :project AND recommendation_id IN (:suggestions)""",
                new MapSqlParameterSource().addValue("project", projectId).addValue("suggestions", suggestionIds)
                        .addValue("user", userId).addValue("at", Timestamp.from(at)));
    }

    /** Load of the endpoint since a time, over at most its newest 24 hours of traffic. */
    public EndpointLoad since(long endpointId, long fingerprintId, Instant since) {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("endpoint", endpointId);
        parameters.put("fingerprint", fingerprintId);
        parameters.put("since", Timestamp.from(since));
        return jdbc.queryForObject(AFTER, parameters, (rs, n) -> new EndpointLoad(rs.getLong("requests"),
                rs.getLong("statements"), rs.getLong("executions"), rs.getLong("duration_ns")));
    }

    private static String load(String fingerprint, String endpoint) {
        return LOAD.replace("{fingerprint}", fingerprint).replace("{endpoint}", endpoint);
    }

    private static FixPlanRow row(ResultSet rs) throws SQLException {
        return new FixPlanRow(rs.getLong("recommendation_id"), instant(rs, "added_at"),
                instant(rs, "code_changed_at"), instant(rs, "restarted_at"), number(rs, "endpoint_id"),
                number(rs, "fingerprint_id"), rs.getString("endpoint"), rs.getString("class_name"),
                rs.getString("method_name"), number(rs, "line_number") == null ? null : rs.getInt("line_number"),
                rs.getString("statement_sql"),
                new EndpointLoad(rs.getLong("before_requests"), rs.getLong("before_statements"),
                        rs.getLong("before_executions"), rs.getLong("before_duration_ns")));
    }

    private static Long number(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
