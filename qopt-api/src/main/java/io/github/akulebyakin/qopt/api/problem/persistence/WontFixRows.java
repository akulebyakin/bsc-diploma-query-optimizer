package io.github.akulebyakin.qopt.api.problem.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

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
            SELECT p.wont_fix_reason, p.wont_fix_at, u.full_name_masked
              FROM problem p
              LEFT JOIN v_user_account_masked u ON u.id = p.wont_fix_by_user_id
             WHERE p.id = :problem AND p.status = 'WONT_FIX'
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public WontFixRows(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Marks a problem, or replaces the reason of a marked one. */
    public void mark(long problemId, String reason, Long userId, Instant at) {
        jdbc.update(MARK, new MapSqlParameterSource().addValue("problem", problemId).addValue("reason", reason)
                .addValue("user", userId).addValue("at", Timestamp.from(at)));
    }

    /** Takes the mark back; does nothing for a problem without it. */
    public void clear(long problemId) {
        jdbc.update(CLEAR, Map.of("problem", problemId));
    }

    public Optional<WontFixRow> find(long problemId) {
        return jdbc.query(FIND, Map.of("problem", problemId), (rs, n) -> new WontFixRow(rs.getString(1),
                rs.getTimestamp(2).toInstant(), rs.getString(3))).stream().findFirst();
    }
}
