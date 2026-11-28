package io.github.akulebyakin.qopt.worker.verification;

import java.util.List;

import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the {@link ReplaySpec} of a claimed verification: recommendation, index DDL, copy file and the parameter
 * shapes of the recommendation's statement (bind values are never recorded, NFR4). The shapes are the combination
 * that the most recorded executions had, the newest on a tie: one atypical last request (an empty search, a NULL, a
 * leading wildcard) no longer decides what is measured or refused (defect E2E-3).
 */
@Repository
class ReplaySpecs {

    private static final TypeReference<List<ParamShape>> SHAPES = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    ReplaySpecs(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** @throws ReplayRefusedException if the verification does not exist any more */
    ReplaySpec load(long verificationId) {
        List<ReplaySpec> specs = jdbc.query("""
                SELECT r.kind, i.index_ddl, r.before_sql, s.file_name, v.repetitions, v.warmup_runs, v.order_seed,
                       v.synthesis_seed, sh.params, sh.executions, sh.recorded
                FROM verification_run v
                JOIN recommendation r ON r.id = v.recommendation_id
                JOIN database_snapshot s ON s.id = v.snapshot_id
                LEFT JOIN index_recommendation i ON i.recommendation_id = r.id
                LEFT JOIN LATERAL (
                    SELECT e.params::text AS params, count(*) AS executions, sum(count(*)) OVER () AS recorded
                    FROM statement_event e
                    JOIN statement_text t ON t.id = e.statement_text_id
                    WHERE e.project_id = v.project_id AND t.normalized_sql = r.before_sql
                    GROUP BY e.params
                    ORDER BY count(*) DESC, max(e.id) DESC
                    LIMIT 1) sh ON true
                WHERE v.id = ?""",
                (rs, n) -> {
                    String params = rs.getString("params");
                    return new ReplaySpec(verificationId, rs.getString("kind"), rs.getString("index_ddl"),
                            rs.getString("before_sql"), params == null ? null : json.readValue(params, SHAPES),
                            rs.getString("file_name"), rs.getInt("repetitions"), rs.getInt("warmup_runs"),
                            rs.getLong("order_seed"), rs.getLong("synthesis_seed"), rs.getLong("executions"),
                            rs.getLong("recorded"));
                }, verificationId);
        if (specs.isEmpty()) {
            throw new ReplayRefusedException("verification " + verificationId + " not found");
        }
        return specs.getFirst();
    }
}
