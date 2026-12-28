package io.github.akulebyakin.qopt.worker.verification;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.worker.analysis.Recommendation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the {@link ReplaySpec} of a claimed verification: recommendation, index DDL, copy file and the parameter
 * shapes of the recommendation's statement (bind values are never recorded, NFR4). The shapes are the combination
 * that the most recorded executions had, the newest on a tie: one atypical last request (an empty search, a NULL, a
 * leading wildcard) no longer decides what is measured or refused (defect E2E-3). Only executions of the chosen
 * period before the start count (ADR 0086). For an N+1 fix it also reads the
 * parent statement and the fix (ADR 0035), and the stored scenario version the job runs, if any (ADR 0042).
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
                       v.synthesis_seed, v.latency_ms, sh.params, sh.executions, sh.recorded,
                       v.scenario_version_id, sv.document::text AS scenario_document, b.batch_rows
                FROM verification_run v
                JOIN recommendation r ON r.id = v.recommendation_id
                JOIN database_snapshot s ON s.id = v.snapshot_id
                LEFT JOIN index_recommendation i ON i.recommendation_id = r.id
                LEFT JOIN batch_write_recommendation b ON b.recommendation_id = r.id
                LEFT JOIN scenario_version sv ON sv.id = v.scenario_version_id
                LEFT JOIN LATERAL (
                    SELECT e.params::text AS params, count(*) AS executions, sum(count(*)) OVER () AS recorded
                    FROM statement_event e
                    JOIN statement_text t ON t.id = e.statement_text_id
                    WHERE e.project_id = v.project_id AND t.normalized_sql = r.before_sql
                      AND (v.workload_period IS NULL
                           OR e.started_at >= v.requested_at - v.workload_period::interval)
                    GROUP BY e.params
                    ORDER BY count(*) DESC, max(e.id) DESC
                    LIMIT 1) sh ON true
                WHERE v.id = ?""",
                (rs, n) -> {
                    String params = rs.getString("params");
                    String kind = rs.getString("kind");
                    long scenarioVersion = rs.getLong("scenario_version_id");
                    Long scenarioVersionId = rs.wasNull() ? null : scenarioVersion;
                    int rows = rs.getInt("batch_rows");
                    Integer batchRows = rs.wasNull() ? null : rows;
                    return new ReplaySpec(verificationId, kind, rs.getString("index_ddl"),
                            rs.getString("before_sql"), params == null ? null : json.readValue(params, SHAPES),
                            rs.getString("file_name"), rs.getInt("repetitions"), rs.getInt("warmup_runs"),
                            rs.getLong("order_seed"), rs.getLong("synthesis_seed"), rs.getLong("executions"),
                            rs.getLong("recorded"), nanos(rs.getBigDecimal("latency_ms")),
                            Recommendation.N_PLUS_ONE_FIX.equals(kind) ? nPlusOne(verificationId) : null,
                            scenarioVersionId, scenarioVersionId == null ? null : rs.getString("scenario_document"),
                            batchRows);
                }, verificationId);
        if (specs.isEmpty()) {
            throw new ReplayRefusedException("verification " + verificationId + " not found");
        }
        return specs.getFirst();
    }

    /** Name of the job's database copy in the upload folder; empty for a file of the server folder (ADR 0078). */
    Optional<String> uploadedFile(long verificationId) {
        return jdbc.query("""
                SELECT s.stored_name FROM verification_run v JOIN database_snapshot s ON s.id = v.snapshot_id
                WHERE v.id = ? AND s.stored_name IS NOT NULL""",
                (rs, n) -> rs.getString(1), verificationId).stream().findFirst();
    }

    /**
     * The fix of the N+1 recommendation and its parent statement: the parent fingerprint of the problem's latest
     * detection, and among its recorded executions the most frequent combination of SQL text and parameter shapes,
     * the newest on a tie (as for the child statement, defect E2E-3). Null without a detail row.
     */
    private ReplaySpec.NPlusOne nPlusOne(long verificationId) {
        return jdbc.query("""
                SELECT o.child_table, o.fk_column, o.parent_table, o.batch_size, o.after_sql_template,
                       o.after_sql_note, ps.normalized_sql AS parent_sql, ps.params, ps.executions, ps.recorded,
                       CASE WHEN o.orm_changes @> jsonb_build_array(jsonb_build_object('type', ?::text))
                            THEN greatest(2, round(ne.repeat_median)::int) END AS ids_per_run
                FROM verification_run v
                JOIN orm_fix_recommendation o ON o.recommendation_id = v.recommendation_id
                JOIN recommendation r ON r.id = v.recommendation_id
                LEFT JOIN LATERAL (
                    SELECT n.parent_fingerprint_id, n.repeat_median
                    FROM problem_detection d
                    JOIN n_plus_one_evidence n ON n.problem_id = d.problem_id AND n.analysis_run_id = d.analysis_run_id
                    WHERE d.problem_id = r.problem_id
                    ORDER BY d.analysis_run_id DESC
                    LIMIT 1) ne ON true
                LEFT JOIN LATERAL (
                    SELECT t.normalized_sql, e.params::text AS params, count(*) AS executions,
                           sum(count(*)) OVER () AS recorded
                    FROM statement_event e
                    JOIN statement_text t ON t.id = e.statement_text_id
                    WHERE e.project_id = v.project_id AND t.fingerprint_id = ne.parent_fingerprint_id
                    GROUP BY t.normalized_sql, e.params
                    ORDER BY count(*) DESC, max(e.id) DESC
                    LIMIT 1) ps ON true
                WHERE v.id = ?""",
                (rs, n) -> {
                    String params = rs.getString("params");
                    int batchSize = rs.getInt("batch_size");
                    Integer batch = rs.wasNull() ? null : batchSize;
                    int ids = rs.getInt("ids_per_run");
                    Integer idsPerRun = rs.wasNull() ? null : ids;
                    return new ReplaySpec.NPlusOne(rs.getString("parent_sql"),
                            params == null ? null : json.readValue(params, SHAPES), rs.getLong("executions"),
                            rs.getLong("recorded"), rs.getString("child_table"), rs.getString("fk_column"),
                            rs.getString("parent_table"), batch, rs.getString("after_sql_template"),
                            rs.getString("after_sql_note"), idsPerRun);
                }, OrmChange.FIND_ALL_BY_ID, verificationId).stream().findFirst().orElse(null);
    }

    /** Milliseconds with three decimals ({@code numeric(8,3)}) to nanoseconds. */
    static long nanos(BigDecimal millis) {
        return millis == null ? 0 : millis.movePointRight(6).longValueExact();
    }
}
