package io.github.akulebyakin.qopt.worker.assistant;

import java.sql.Types;
import java.util.List;
import java.util.Objects;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.Problem;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

/**
 * Storage of the assistant (V22, ADR 0027): every answer in {@code assistant_answer}, its candidates as ordinary
 * recommendations with {@code origin = 'ASSISTANT'} and {@code status = 'UNVERIFIED'}, linked in
 * {@code assistant_recommendation}. A candidate index with the DDL of an existing recommendation of the project is that
 * recommendation (ADR 0034): it is linked, not duplicated, and keeps its origin.
 */
@Repository
class AssistantRepository {

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    AssistantRepository(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** True when this problem was already asked this prompt: answers are cached by prompt hash (ADR 0027). */
    boolean asked(long problemId, String promptSha256) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM assistant_answer WHERE problem_id = ? AND prompt_sha256 = ?)""",
                Boolean.class, problemId, promptSha256));
    }

    /** Stores the answer and, when it is used, its candidates; one transaction. Returns the answer id. */
    @Transactional
    long store(long projectId, long problemId, String problemKey, String beforeSql, String schema, String table,
               String provider, String promptSha256, AssistantClient.Reply reply, AssistantAnswer answer) {
        long answerId = Objects.requireNonNull(jdbc.queryForObject("""
                INSERT INTO assistant_answer (project_id, problem_id, provider, model, prompt_sha256, input_tokens,
                                              output_tokens, outcome, outcome_note, answer)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                RETURNING id""", Long.class,
                projectId, problemId, provider, reply == null ? null : reply.model(), promptSha256,
                reply == null ? null : reply.inputTokens(), reply == null ? null : reply.outputTokens(),
                answer.outcome(), answer.note(), storedAnswer(reply)), "INSERT ... RETURNING id returned no row");
        if (!AssistantAnswer.USED.equals(answer.outcome())) {
            return answerId;
        }
        for (AssistantAnswer.Candidate c : answer.candidates()) {
            long recommendationId = "CREATE_INDEX".equals(c.kind())
                    ? index(projectId, problemId, beforeSql, schema, table, c.sql(), answer.explanation())
                    : rewrite(projectId, problemId, problemKey, beforeSql, c.sql(), answer.explanation());
            jdbc.update("""
                    INSERT INTO assistant_recommendation (answer_id, recommendation_id, project_id)
                    VALUES (?, ?, ?) ON CONFLICT DO NOTHING""", answerId, recommendationId, projectId);
        }
        return answerId;
    }

    private long index(long projectId, long problemId, String beforeSql, String schema, String table, String ddl,
                       String explanation) {
        long id = insert(projectId, problemId, StatementFingerprint.sha256("CREATE_INDEX\n" + ddl), "CREATE_INDEX",
                summary("index", explanation), beforeSql);
        jdbc.update("""
                INSERT INTO index_recommendation (recommendation_id, table_schema, table_name, index_ddl)
                VALUES (?, ?, ?, ?) ON CONFLICT (recommendation_id) DO NOTHING""", id, schema, table, ddl);
        return id;
    }

    private long rewrite(long projectId, long problemId, String problemKey, String beforeSql, String sql,
                         String explanation) {
        long id = insert(projectId, problemId, StatementFingerprint.sha256(problemKey + "\nQUERY_REWRITE\n" + sql),
                "QUERY_REWRITE", summary("rewrite", explanation), beforeSql);
        jdbc.update("""
                INSERT INTO rewrite_recommendation (recommendation_id, rewritten_sql, explanation)
                VALUES (?, ?, ?) ON CONFLICT (recommendation_id) DO NOTHING""", ps -> {
                    ps.setLong(1, id);
                    ps.setString(2, sql);
                    if (explanation == null) {
                        ps.setNull(3, Types.VARCHAR);
                    } else {
                        ps.setString(3, explanation);
                    }
                });
        return id;
    }

    /** A new recommendation, or the existing one with the same key (whose origin and status are kept). */
    private long insert(long projectId, long problemId, String key, String kind, String summary, String beforeSql) {
        Long existing = jdbc.query("""
                SELECT id FROM recommendation WHERE project_id = ? AND recommendation_key = ?""",
                rs -> rs.next() ? rs.getLong(1) : null, projectId, key);
        if (existing != null) {
            return existing;
        }
        Long id = jdbc.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, status, origin, summary,
                                            before_sql)
                VALUES (?, ?, ?, ?, 'UNVERIFIED', 'ASSISTANT', ?, ?)
                RETURNING id""", Long.class, projectId, problemId, key, kind, summary, beforeSql);
        return Objects.requireNonNull(id, "INSERT ... RETURNING id returned no id");
    }

    /** US3.4: an assistant proposal is labelled as generated and unverified. */
    static String summary(String what, String explanation) {
        String first = explanation == null ? "" : explanation.strip().split("(?<=[.!?])\\s+", 2)[0];
        if (first.length() > 200) {
            first = first.substring(0, 197) + "...";
        }
        return "Generated, unverified " + what + (first.isEmpty() ? "" : ": " + first);
    }

    private String storedAnswer(AssistantClient.Reply reply) {
        if (reply == null || reply.text() == null || reply.text().isBlank()) {
            return null;
        }
        try {
            return json.writeValueAsString(json.readTree(reply.text()));
        } catch (RuntimeException e) {
            // not JSON: kept as a JSON string, so the evidence shows what came back
            return json.writeValueAsString(reply.text());
        }
    }

    /**
     * Open full-scan problems of the project with the evidence of their latest detection, largest share of the
     * endpoint's time first. The statement is a recorded text of the problem's fingerprint, as the detector stores it
     * in {@code before_sql}, so a verification finds its executions. Reads the tables the worker may read, not the
     * owner's view {@code v_problem_list}.
     */
    List<Problem> openFullScans(long projectId) {
        return jdbc.query("""
                SELECT p.id, e.name AS endpoint, f.fingerprint, t.normalized_sql, d.calls, d.total_duration_ns,
                       d.share_of_endpoint_time, l.class_name, l.method_name, l.line_number,
                       s.table_schema, s.table_name, s.table_rows, s.plan_rows, s.scan_filter, s.no_suggestion_reason
                FROM problem p
                JOIN LATERAL (SELECT * FROM problem_detection d WHERE d.problem_id = p.id
                              ORDER BY d.analysis_run_id DESC LIMIT 1) d ON true
                JOIN full_scan_evidence s ON s.problem_id = p.id AND s.analysis_run_id = d.analysis_run_id
                JOIN query_fingerprint f ON f.id = p.fingerprint_id
                JOIN LATERAL (SELECT normalized_sql FROM statement_text WHERE fingerprint_id = p.fingerprint_id
                              ORDER BY id LIMIT 1) t ON true
                LEFT JOIN endpoint e ON e.id = p.endpoint_id
                LEFT JOIN code_location l ON l.id = p.code_location_id
                WHERE p.project_id = ? AND p.type = 'FULL_SCAN' AND p.status = 'OPEN'
                ORDER BY d.share_of_endpoint_time DESC NULLS LAST, p.id""", (rs, n) -> {
                    int line = rs.getInt("line_number");
                    Integer lineNumber = rs.wasNull() ? null : line;
                    return new Problem(rs.getLong("id"), Problem.FULL_SCAN, Problem.OPEN, rs.getString("endpoint"),
                            rs.getString("fingerprint"), rs.getString("normalized_sql"), rs.getLong("calls"),
                            rs.getLong("total_duration_ns"), rs.getObject("share_of_endpoint_time", Double.class),
                            new StatementRow.Location(rs.getString("class_name"), rs.getString("method_name"),
                                    lineNumber), null,
                            new Problem.FullScan(rs.getString("table_schema"), rs.getString("table_name"),
                                    rs.getDouble("table_rows"), rs.getDouble("plan_rows"), rs.getString("scan_filter"),
                                    rs.getString("no_suggestion_reason")));
                }, projectId);
    }

    /** Problem key of a problem (identity across runs, part of a rewrite's key). */
    String problemKey(long problemId) {
        return jdbc.queryForObject("SELECT problem_key FROM problem WHERE id = ?", String.class, problemId);
    }
}
