package io.github.akulebyakin.qopt.api.problem.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The mark "Won't fix" in the table {@code problem} (ADR 0099), the only columns of a problem that this service writes
 * (V47). The procedure {@code complete_analysis_run} leaves a marked problem as it is.
 */
@Repository
public class WontFixRows {

    private static final String MARK = """
            UPDATE problem
               SET status = 'WONT_FIX', wont_fix_reason = :reason, wont_fix_at = :at, wont_fix_by_user_id = :user
             WHERE id = :problem
            """;

    /** Back to what the latest analysis of the project says about the problem. */
    private static final String CLEAR = """
            UPDATE problem p
               SET status = CASE WHEN EXISTS (
                       SELECT 1 FROM problem_detection d
                        WHERE d.problem_id = p.id
                          AND d.analysis_run_id = (SELECT r.id FROM analysis_run r WHERE r.project_id = p.project_id
                                                    ORDER BY r.started_at DESC, r.id DESC LIMIT 1))
                       THEN 'OPEN' ELSE 'NOT_DETECTED' END,
                   wont_fix_reason = NULL, wont_fix_at = NULL, wont_fix_by_user_id = NULL
             WHERE p.id = :problem AND p.status = 'WONT_FIX'
            """;

    private static final String FIND = """
            SELECT p.id, p.wont_fix_reason, p.wont_fix_at, u.full_name_masked
              FROM problem p
              LEFT JOIN v_user_account_masked u ON u.id = p.wont_fix_by_user_id
             WHERE p.id IN (:problems) AND p.status = 'WONT_FIX'
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public WontFixRows(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Marks a problem, or replaces the reason of a marked one. Its fixes leave the fix plan, as a problem is either in
     * the plan or rejected (ADR 0107); those that were seen to work live stay.
     */
    public void mark(long problemId, String reason, Long userId, Instant at) {
        jdbc.update(MARK, new MapSqlParameterSource().addValue("problem", problemId).addValue("reason", reason)
                .addValue("user", userId).addValue("at", Timestamp.from(at)));
        jdbc.update("DELETE FROM fix_plan_item WHERE problem_id = :problem AND fixed_at IS NULL",
                Map.of("problem", problemId));
    }

    /** Takes the mark back; does nothing for a problem without it. */
    public void clear(long problemId) {
        jdbc.update(CLEAR, Map.of("problem", problemId));
    }

    /** The marks of these problems by the id of the problem. */
    public Map<Long, WontFixRow> find(Collection<Long> problemIds) {
        if (problemIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, WontFixRow> marks = new HashMap<>();
        jdbc.query(FIND, Map.of("problems", problemIds), rs -> {
            marks.put(rs.getLong(1), new WontFixRow(rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getString(4)));
        });
        return marks;
    }
}
