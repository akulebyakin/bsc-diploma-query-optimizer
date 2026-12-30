package io.github.akulebyakin.qopt.api.fixplan.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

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

    /** Time a connection was kept by the runs of {endpoint}; a run without a value kept it for less than 0.1 s. */
    private static final String HELD = """
            SELECT count(*) AS runs, count(*) FILTER (WHERE r.connection_ns >= 1000000000) AS long_holds,
                   coalesce(percentile_cont(0.5) WITHIN GROUP (ORDER BY coalesce(r.connection_ns, 0)), 0)::bigint
                       AS median_ns,
                   coalesce(max(r.connection_ns), 0) AS max_ns
              FROM request_event r
             WHERE r.endpoint_id = {endpoint}
            """;

    /** Of the problem, and of the suggestion when there is one. */
    private static final String ADD = """
            INSERT INTO fix_plan_item (project_id, problem_id, recommendation_id, added_by_user_id,
                                       before_requests, before_statements, before_executions, before_duration_ns,
                                       before_runs, before_long_holds, before_held_median_ns, before_held_max_ns)
            SELECT p.project_id, p.id, CAST(:suggestion AS bigint), CAST(:user AS bigint),
                   l.requests, l.statements, l.executions, l.duration_ns,
                   h.runs, h.long_holds, h.median_ns, h.max_ns
              FROM problem p
              CROSS JOIN LATERAL (
            """ + load("p.fingerprint_id", "p.endpoint_id") + """
                 AND e.started_at >= (SELECT max(n.started_at) FROM statement_event n
                                       WHERE n.endpoint_id = p.endpoint_id) - interval '24 hours') l
              LEFT JOIN LATERAL (
            """ + HELD.replace("{endpoint}", "p.endpoint_id") + """
                 AND r.started_at >= (SELECT max(n.started_at) FROM request_event n
                                       WHERE n.endpoint_id = p.endpoint_id) - interval '24 hours') h
                     ON p.type = 'HELD_CONNECTION' AND h.runs > 0
             WHERE p.id = :problem AND p.project_id = :project
            ON CONFLICT DO NOTHING
            """;

    private static final String ROWS = """
            SELECT i.*, p.endpoint_id, p.fingerprint_id, v.type, v.subject, v.endpoint, v.class_name, v.method_name,
                   v.line_number, v.statement_sql, e.table_name, e.scan_filter,
                   (SELECT f.value FROM problem_fact f JOIN analysis_run a ON a.id = f.analysis_run_id
                     WHERE f.problem_id = p.id AND f.name = 'advice'
                     ORDER BY a.started_at DESC, a.id DESC LIMIT 1) AS advice,
                   s.first_start, s.last_start,
                   EXISTS (SELECT 1 FROM mapping_report m WHERE m.project_id = i.project_id) AS reports_starts,
                   u.full_name_masked AS code_changed_by, r.number AS pull_number, r.url AS pull_url
              FROM fix_plan_item i
              LEFT JOIN LATERAL (
                    SELECT min(m.received_at) AS first_start, max(m.received_at) AS last_start
                      FROM mapping_report m
                     WHERE m.project_id = i.project_id AND m.received_at > i.code_changed_at) s ON true
              LEFT JOIN v_user_account_masked u ON u.id = i.code_changed_by_user_id
              LEFT JOIN LATERAL (
                    SELECT q.number, q.url FROM fix_pull_request q
                      JOIN fix_pull_request_item x ON x.pull_request_id = q.id
                     WHERE x.fix_plan_item_id = i.id AND q.status = 'MERGED' AND q.finished_at >= i.code_changed_at
                     ORDER BY q.id DESC LIMIT 1) r ON true
              JOIN problem p ON p.id = i.problem_id
              JOIN v_problem_list v ON v.problem_id = p.id
              LEFT JOIN full_scan_evidence e ON e.problem_id = p.id AND e.analysis_run_id = v.last_run_id
             WHERE i.project_id = :project
             ORDER BY i.added_at, i.id
            """;

    private static final String AFTER = load(":fingerprint", ":endpoint") + """
               AND e.started_at >= greatest(CAST(:since AS timestamptz),
                                            (SELECT max(n.started_at) FROM statement_event n
                                              WHERE n.endpoint_id = :endpoint) - interval '24 hours')
            """;

    private static final String HELD_AFTER = HELD.replace("{endpoint}", ":endpoint") + """
               AND r.started_at >= greatest(CAST(:since AS timestamptz),
                                            (SELECT max(n.started_at) FROM request_event n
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

    /**
     * Adds a problem of the project, with a suggestion or (null) with the advice alone, and with the load of its
     * endpoint now; does nothing when it is in the plan.
     */
    public void add(long projectId, long problemId, Long suggestionId, Long userId) {
        jdbc.update(ADD, new MapSqlParameterSource().addValue("project", projectId).addValue("problem", problemId)
                .addValue("suggestion", suggestionId).addValue("user", userId));
    }

    /** The team marked the problem "Won't fix" (ADR 0099). */
    public boolean isRejected(long problemId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM problem WHERE id = :problem AND status = 'WONT_FIX')",
                Map.of("problem", problemId), Boolean.class));
    }

    public boolean isProblemOf(long projectId, long problemId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM problem WHERE id = :problem AND project_id = :project)",
                Map.of("project", projectId, "problem", problemId), Boolean.class));
    }

    public void remove(long projectId, long fixId) {
        jdbc.update("DELETE FROM fix_plan_item WHERE project_id = :project AND id = :fix",
                Map.of("project", projectId, "fix", fixId));
    }

    public void codeChanged(long projectId, Collection<Long> fixIds, Long userId, Instant at) {
        jdbc.update("""
                UPDATE fix_plan_item SET code_changed_at = :at, code_changed_by_user_id = CAST(:user AS bigint),
                       fixed_at = NULL, after_requests = NULL, after_statements = NULL, after_executions = NULL,
                       after_duration_ns = NULL, after_held_median_ns = NULL, after_held_max_ns = NULL
                 WHERE project_id = :project AND id IN (:fixes)""",
                new MapSqlParameterSource().addValue("project", projectId).addValue("fixes", fixIds)
                        .addValue("user", userId).addValue("at", Timestamp.from(at)));
    }

    /** The code does not have the fix after all: the change and its result are forgotten. */
    public void codeNotChanged(long projectId, long fixId) {
        jdbc.update("""
                UPDATE fix_plan_item SET code_changed_at = NULL, code_changed_by_user_id = NULL, fixed_at = NULL,
                       after_requests = NULL, after_statements = NULL, after_executions = NULL,
                       after_duration_ns = NULL, after_held_median_ns = NULL, after_held_max_ns = NULL
                 WHERE project_id = :project AND id = :fix""", Map.of("project", projectId, "fix", fixId));
    }

    /**
     * Keeps the result of a fix that works live; does nothing for one that has it, or whose change was taken back in
     * the meantime.
     *
     * @param held null unless the problem is a held connection
     */
    public void fixed(long fixId, Instant codeChangedAt, Instant at, EndpointLoad after, HeldTime held) {
        jdbc.update("""
                UPDATE fix_plan_item
                   SET fixed_at = :at, after_requests = :requests, after_statements = :statements,
                       after_executions = :executions, after_duration_ns = :duration,
                       after_held_median_ns = CAST(:median AS bigint), after_held_max_ns = CAST(:max AS bigint)
                 WHERE id = :fix AND code_changed_at = :changed AND fixed_at IS NULL""",
                new MapSqlParameterSource().addValue("fix", fixId).addValue("changed", Timestamp.from(codeChangedAt))
                        .addValue("at", Timestamp.from(at)).addValue("requests", after.requests())
                        .addValue("statements", after.statements()).addValue("executions", after.executions())
                        .addValue("duration", after.durationNs())
                        .addValue("median", held == null ? null : held.medianNs())
                        .addValue("max", held == null ? null : held.maxNs()));
    }

    /** Where the application of the project runs; null when nobody has said it. */
    public String applicationUrl(long projectId) {
        return jdbc.query("SELECT application_url FROM project WHERE id = :project", Map.of("project", projectId),
                (rs, n) -> rs.getString(1)).stream().filter(Objects::nonNull).findFirst().orElse(null);
    }

    public void applicationUrl(long projectId, String url) {
        jdbc.update("UPDATE project SET application_url = :url WHERE id = :project",
                new MapSqlParameterSource().addValue("project", projectId).addValue("url", url));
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

    /** How long the endpoint kept a connection since a time, over at most its newest 24 hours of traffic. */
    public HeldTime heldSince(long endpointId, Instant since) {
        return jdbc.queryForObject(HELD_AFTER, Map.of("endpoint", endpointId, "since", Timestamp.from(since)),
                (rs, n) -> new HeldTime(rs.getLong("runs"), rs.getLong("long_holds"), rs.getLong("median_ns"),
                        rs.getLong("max_ns")));
    }

    private static String load(String fingerprint, String endpoint) {
        return LOAD.replace("{fingerprint}", fingerprint).replace("{endpoint}", endpoint);
    }

    private static FixPlanRow row(ResultSet rs) throws SQLException {
        return new FixPlanRow(rs.getLong("id"), rs.getLong("problem_id"), number(rs, "recommendation_id"),
                ProblemType.valueOf(rs.getString("type")), rs.getString("subject"), rs.getString("table_name"),
                rs.getString("scan_filter"), instant(rs, "added_at"),
                instant(rs, "code_changed_at"), instant(rs, "first_start"), instant(rs, "last_start"),
                number(rs, "endpoint_id"),
                number(rs, "fingerprint_id"), rs.getString("endpoint"), rs.getString("class_name"),
                rs.getString("method_name"), number(rs, "line_number") == null ? null : rs.getInt("line_number"),
                rs.getString("statement_sql"), rs.getString("advice"),
                new EndpointLoad(rs.getLong("before_requests"), rs.getLong("before_statements"),
                        rs.getLong("before_executions"), rs.getLong("before_duration_ns")),
                number(rs, "before_runs") == null ? null : new HeldTime(rs.getLong("before_runs"),
                        rs.getLong("before_long_holds"), rs.getLong("before_held_median_ns"),
                        rs.getLong("before_held_max_ns")),
                rs.getBoolean("reports_starts"), rs.getString("code_changed_by"),
                rs.getObject("pull_number", Integer.class), rs.getString("pull_url"), instant(rs, "fixed_at"),
                new EndpointLoad(rs.getLong("after_requests"), rs.getLong("after_statements"),
                        rs.getLong("after_executions"), rs.getLong("after_duration_ns")),
                number(rs, "after_held_median_ns") == null ? null
                        : new HeldTime(rs.getLong("after_requests"), 0, rs.getLong("after_held_median_ns"),
                                rs.getLong("after_held_max_ns")));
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
