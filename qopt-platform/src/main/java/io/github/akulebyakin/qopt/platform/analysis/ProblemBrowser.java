package io.github.akulebyakin.qopt.platform.analysis;

import io.github.akulebyakin.qopt.worker.analysis.Problem;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read model of the Problems pages SCR-05 and SCR-06 (issue #60): the filtered and sorted problem list, the details of
 * one problem, the queries of one sample request and the suggestions with their latest verdict. Read-only; reads the
 * views of V11 ({@code v_problem_list}, {@code v_recommendation_overview}) and the evidence tables of V8.
 */
@Repository
public class ProblemBrowser {

    /** Filter of SCR-05; {@code null} means "All". {@code periodDays} limits problems by their last detection. */
    public record Filter(String endpoint, String type, String status, int periodDays, Sort sort) {
    }

    /** Sort of SCR-05: share of time (default) or calls, always descending. */
    public enum Sort { SHARE, CALLS }

    /**
     * One problem with the numbers of its latest detection.
     *
     * @param table      N+1: the table the repeated statement reads; full scan: the scanned table (null if unknown)
     * @param repeatMax  N+1: most repeated executions of the statement in one request; 0 for a full scan
     * @param tableRows  full scan: planner estimate of the table rows; 0 for N+1
     * @param planRows   full scan: planner estimate of the returned rows; 0 for N+1
     * @param scanFilter full scan: the filter of the scan node, if any
     */
    public record Row(long id, String type, String status, String endpoint, String statementSql, long calls,
                      double share, StatementRow.Location location, String table, int repeatMax,
                      double tableRows, double planRows, String scanFilter) {

        public boolean nPlusOne() {
            return Problem.N_PLUS_ONE.equals(type);
        }

        /** {@code Class.method()} of the place in code, or null when no application frame was recorded. */
        public String place() {
            if (location == null || location.className() == null) {
                return null;
            }
            String cls = location.className();
            String simple = cls.substring(cls.lastIndexOf('.') + 1);
            return location.methodName() == null ? simple : simple + "." + location.methodName() + "()";
        }
    }

    /**
     * Queries of one request that ran the problem's statement most often, in order; {@code true} marks the
     * problem's statement. Empty when no request was recorded.
     */
    public record RequestStrip(List<Boolean> repeated) {

        public int total() {
            return repeated.size();
        }

        public long repeatedCount() {
            return repeated.stream().filter(Boolean::booleanValue).count();
        }

        /** 1-based ranges of the repeated queries, e.g. "4-6, 8-10, 12"; the text alternative of the strip. */
        public String ranges() {
            List<String> parts = new ArrayList<>();
            int start = -1;
            for (int i = 0; i <= repeated.size(); i++) {
                boolean on = i < repeated.size() && repeated.get(i);
                if (on && start < 0) {
                    start = i;
                } else if (!on && start >= 0) {
                    parts.add(start == i - 1 ? String.valueOf(start + 1) : (start + 1) + "-" + i);
                    start = -1;
                }
            }
            return String.join(", ", parts);
        }
    }

    /**
     * A suggestion of a problem with the change to show on its card and the verdict of its latest verification.
     *
     * @param change        the change in one line: index DDL, first ORM change or the rewritten query
     * @param changesData   the replayed statement is not a read query, so it cannot be verified (I-06)
     * @param verdict       verdict code of the latest verification, null when not tested
     */
    public record Suggestion(long id, String kind, String status, String summary, String change,
                             boolean changesData, Long verificationRunId, String verdict) {
    }

    private static final int MAX_STRIP = 200;
    private static final Pattern READ_QUERY = Pattern.compile("^\\s*\\(?\\s*(select|with)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FROM_TABLE = Pattern.compile("\\bfrom\\s+([A-Za-z_][\\w.]*)",
            Pattern.CASE_INSENSITIVE);

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public ProblemBrowser(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public boolean hasStatements(long projectId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM statement_event WHERE project_id = ?)", Boolean.class, projectId));
    }

    /** Endpoints that have at least one problem, for the Endpoint filter. */
    public List<String> endpoints(long projectId) {
        return jdbc.queryForList("""
                SELECT DISTINCT endpoint FROM v_problem_list
                WHERE project_id = ? AND endpoint IS NOT NULL ORDER BY endpoint""", String.class, projectId);
    }

    private static final String ROW_SELECT = """
            SELECT v.problem_id, v.type, v.status, v.endpoint, v.statement_sql, v.calls,
                   v.share_of_endpoint_time, v.class_name, v.method_name, v.line_number,
                   coalesce(s.table_name, o.child_table) AS table_name,
                   coalesce(n.repeat_max, 0) AS repeat_max,
                   coalesce(s.table_rows, 0) AS table_rows, coalesce(s.plan_rows, 0) AS plan_rows, s.scan_filter
            FROM v_problem_list v
            LEFT JOIN n_plus_one_evidence n ON n.problem_id = v.problem_id AND n.analysis_run_id = v.last_run_id
            LEFT JOIN full_scan_evidence s ON s.problem_id = v.problem_id AND s.analysis_run_id = v.last_run_id
            LEFT JOIN LATERAL (SELECT f.child_table FROM recommendation r
                               JOIN orm_fix_recommendation f ON f.recommendation_id = r.id
                               WHERE r.problem_id = v.problem_id ORDER BY r.id LIMIT 1) o ON true
            """;

    public List<Row> list(long projectId, Filter filter) {
        String order = filter.sort() == Sort.CALLS
                ? "v.calls DESC, v.share_of_endpoint_time DESC"
                : "v.share_of_endpoint_time DESC, v.calls DESC";
        return jdbc.query(ROW_SELECT + """
                WHERE v.project_id = ?
                  AND v.last_detected_at >= now() - make_interval(days => ?)
                  AND (?::text IS NULL OR v.endpoint = ?)
                  AND (?::text IS NULL OR v.type = ?)
                  AND (?::text IS NULL OR v.status = ?)
                ORDER BY """ + " " + order + ", v.problem_id",
                (rs, n) -> row(rs), projectId, filter.periodDays(), filter.endpoint(), filter.endpoint(),
                filter.type(), filter.type(), filter.status(), filter.status());
    }

    public Optional<Row> problem(long projectId, long problemId) {
        return jdbc.query(ROW_SELECT + " WHERE v.project_id = ? AND v.problem_id = ?",
                (rs, n) -> row(rs), projectId, problemId).stream().findFirst();
    }

    /** SCR-06 "Queries of one request": the request that ran the problem's statement most often. */
    public RequestStrip requestStrip(long projectId, long problemId) {
        List<Boolean> marks = jdbc.query("""
                WITH target AS (SELECT fingerprint_id, endpoint_id FROM problem WHERE id = ? AND project_id = ?),
                     req AS (SELECT e.request_id
                             FROM statement_event e
                             JOIN statement_text t ON t.id = e.statement_text_id
                             JOIN target ON t.fingerprint_id = target.fingerprint_id
                             WHERE e.project_id = ? AND e.request_id IS NOT NULL
                               AND e.endpoint_id IS NOT DISTINCT FROM target.endpoint_id
                             GROUP BY e.request_id ORDER BY count(*) DESC, e.request_id LIMIT 1)
                SELECT t.fingerprint_id = target.fingerprint_id AS repeated
                FROM statement_event e
                JOIN statement_text t ON t.id = e.statement_text_id
                JOIN req ON req.request_id = e.request_id
                CROSS JOIN target
                WHERE e.project_id = ?
                ORDER BY e.started_at, e.id
                LIMIT ?""", (rs, n) -> rs.getBoolean(1), problemId, projectId, projectId, projectId, MAX_STRIP);
        return new RequestStrip(marks);
    }

    public List<Suggestion> suggestions(long projectId, long problemId) {
        return jdbc.query("""
                SELECT c.recommendation_id, c.kind, c.status, c.summary, r.before_sql,
                       coalesce(i.index_ddl, w.rewritten_sql, o.supporting_index_ddl) AS change_sql,
                       o.orm_changes, c.verification_run_id, c.verdict
                FROM v_recommendation_overview c
                JOIN recommendation r ON r.id = c.recommendation_id
                LEFT JOIN index_recommendation i ON i.recommendation_id = c.recommendation_id
                LEFT JOIN orm_fix_recommendation o ON o.recommendation_id = c.recommendation_id
                LEFT JOIN rewrite_recommendation w ON w.recommendation_id = c.recommendation_id
                WHERE c.project_id = ? AND c.problem_id = ?
                ORDER BY c.recommendation_id""", (rs, n) -> suggestion(rs), projectId, problemId);
    }

    private Suggestion suggestion(ResultSet rs) throws SQLException {
        String change = rs.getString("change_sql");
        String orm = rs.getString("orm_changes");
        if (orm != null) {
            JsonNode changes = json.readTree(orm);
            if (changes.isArray() && !changes.isEmpty()) {
                JsonNode first = changes.get(0);
                String snippet = first.path("snippet").asString("");
                String target = first.path("target").asString("");
                change = snippet.isEmpty() ? change : target.isEmpty() ? snippet : snippet + " on " + target;
            }
        }
        long run = rs.getLong("verification_run_id");
        Long runId = rs.wasNull() ? null : run;
        return new Suggestion(rs.getLong("recommendation_id"), rs.getString("kind"), rs.getString("status"),
                rs.getString("summary"), change, !READ_QUERY.matcher(rs.getString("before_sql")).find(), runId,
                rs.getString("verdict"));
    }

    private static Row row(ResultSet rs) throws SQLException {
        String sql = rs.getString("statement_sql");
        String table = rs.getString("table_name");
        if (table == null && sql != null) {
            var m = FROM_TABLE.matcher(sql);
            table = m.find() ? m.group(1) : null;
        }
        int line = rs.getInt("line_number");
        Integer lineNumber = rs.wasNull() ? null : line;
        var location = new StatementRow.Location(rs.getString("class_name"), rs.getString("method_name"), lineNumber);
        return new Row(rs.getLong("problem_id"), rs.getString("type"), rs.getString("status"),
                rs.getString("endpoint"), sql, rs.getLong("calls"), rs.getDouble("share_of_endpoint_time"),
                location, table, rs.getInt("repeat_max"), rs.getDouble("table_rows"), rs.getDouble("plan_rows"),
                rs.getString("scan_filter"));
    }
}
