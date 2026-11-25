package io.github.akulebyakin.qopt.platform.verification;

import io.github.akulebyakin.qopt.worker.verification.VerificationRepository;

import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link VerificationService} on the platform database (V9-V11): requests are queued through
 * {@link VerificationRepository}, results are read from the stored evidence, decisions change the suggestion status
 * so that the triggers of V10 check the lifecycle and write the history.
 */
@Service
public class JdbcVerificationService implements VerificationService {

    /** Warm-up runs per variant before the measured runs (ADR 0005, fixed; shown under "Conditions of the run"). */
    static final int WARMUP_RUNS = 3;
    private static final Pattern READ_QUERY = Pattern.compile("^\\s*\\(?\\s*(select|with)\\b", Pattern.CASE_INSENSITIVE);

    private final JdbcTemplate jdbc;
    private final VerificationRepository verifications;
    private final JsonMapper json;
    private final SecureRandom random = new SecureRandom();

    JdbcVerificationService(JdbcTemplate jdbc, VerificationRepository verifications, JsonMapper json) {
        this.jdbc = jdbc;
        this.verifications = verifications;
        this.json = json;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    @Override
    public Optional<Suggestion> suggestion(long projectId, long recommendationId) {
        return jdbc.query("""
                SELECT r.id, r.project_id, r.problem_id, p.type, e.name AS endpoint, r.kind, r.status, r.summary,
                       r.before_sql, coalesce(i.index_ddl, w.rewritten_sql, o.supporting_index_ddl) AS change_sql,
                       o.orm_changes
                FROM recommendation r
                JOIN problem p ON p.id = r.problem_id
                LEFT JOIN endpoint e ON e.id = p.endpoint_id
                LEFT JOIN index_recommendation i ON i.recommendation_id = r.id
                LEFT JOIN orm_fix_recommendation o ON o.recommendation_id = r.id
                LEFT JOIN rewrite_recommendation w ON w.recommendation_id = r.id
                WHERE r.project_id = ? AND r.id = ?""", (rs, n) -> {
            String change = rs.getString("change_sql");
            String orm = rs.getString("orm_changes");
            if (orm != null) {
                JsonNode changes = json.readTree(orm);
                if (changes.isArray() && !changes.isEmpty()) {
                    String snippet = changes.get(0).path("snippet").asString("");
                    String target = changes.get(0).path("target").asString("");
                    change = snippet.isEmpty() ? change : target.isEmpty() ? snippet : snippet + " on " + target;
                }
            }
            return new Suggestion(rs.getLong("id"), rs.getLong("project_id"), rs.getLong("problem_id"),
                    rs.getString("type"), rs.getString("endpoint"), rs.getString("kind"), rs.getString("status"),
                    rs.getString("summary"), change, !READ_QUERY.matcher(rs.getString("before_sql")).find());
        }, projectId, recommendationId).stream().findFirst();
    }

    @Override
    public List<Snapshot> snapshots(long projectId) {
        return jdbc.query("""
                SELECT id, file_name, size_bytes, server_version, registered_at FROM database_snapshot
                WHERE project_id = ? ORDER BY registered_at DESC, id DESC""",
                (rs, n) -> new Snapshot(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getString(4),
                        instant(rs, "registered_at")), projectId);
    }

    @Override
    public long workloadRequests(long projectId, long recommendationId) {
        Long count = jdbc.queryForObject("""
                SELECT count(DISTINCT e.request_id)
                FROM recommendation r
                JOIN problem p ON p.id = r.problem_id
                JOIN statement_text t ON t.fingerprint_id = p.fingerprint_id
                JOIN statement_event e ON e.statement_text_id = t.id AND e.project_id = r.project_id
                WHERE r.project_id = ? AND r.id = ? AND e.request_id IS NOT NULL
                  AND e.endpoint_id IS NOT DISTINCT FROM p.endpoint_id""", Long.class, projectId, recommendationId);
        return count == null ? 0 : count;
    }

    @Override
    public long start(long projectId, long recommendationId, long snapshotId, int runs, long userId) {
        return verifications.request(new VerificationRepository.Request(projectId, recommendationId, snapshotId,
                userId, runs, WARMUP_RUNS, random.nextLong(), random.nextLong()));
    }

    @Override
    public Optional<Long> latestVerification(long projectId, long recommendationId) {
        return jdbc.queryForList("""
                SELECT id FROM verification_run WHERE project_id = ? AND recommendation_id = ?
                ORDER BY requested_at DESC, id DESC LIMIT 1""", Long.class, projectId, recommendationId)
                .stream().findFirst();
    }

    @Override
    public Optional<Verification> verification(long projectId, long verificationId) {
        record Head(long recommendationId, String requestedBy, Instant requestedAt, Instant startedAt,
                    Instant finishedAt, String snapshotFile, int queuedAhead) {
        }
        Optional<Head> head = jdbc.query("""
                SELECT v.recommendation_id, mask_full_name(u.full_name) AS requested_by, v.requested_at,
                       v.started_at, v.finished_at, s.file_name,
                       (SELECT count(*) FROM verification_run q
                        WHERE q.status = 'QUEUED' AND (q.requested_at, q.id) < (v.requested_at, v.id)) AS ahead
                FROM verification_run v
                JOIN database_snapshot s ON s.id = v.snapshot_id
                LEFT JOIN user_account u ON u.id = v.requested_by_user_id
                WHERE v.project_id = ? AND v.id = ?""",
                (rs, n) -> new Head(rs.getLong(1), rs.getString(2), instant(rs, "requested_at"),
                        instant(rs, "started_at"), instant(rs, "finished_at"), rs.getString(6), rs.getInt(7)),
                projectId, verificationId).stream().findFirst();
        if (head.isEmpty()) {
            return Optional.empty();
        }
        Head h = head.get();
        Suggestion suggestion = suggestion(projectId, h.recommendationId()).orElseThrow();
        VerificationRepository.StoredVerification stored = verifications.find(verificationId).orElseThrow();
        List<Run> runs = stored.measurements().stream()
                .map(m -> new Run(m.sequenceNo(), m.variant(), m.warmup(), m.durationNanos(), m.statementCount()))
                .toList();
        Verdict verdict = stored.verdict() == null ? null : new Verdict(stored.verdict().verdict(),
                stored.verdict().ratio(), stored.verdict().ciLower(), stored.verdict().ciUpper(),
                stored.verdict().baselineCv());
        Metrics metrics = verdict == null ? null : jdbc.query("""
                SELECT before_runs, after_runs, before_median_ns, after_median_ns, before_p95_ns, after_p95_ns,
                       speedup, before_avg_statements, after_avg_statements
                FROM v_verification_summary WHERE verification_run_id = ?""",
                (rs, n) -> new Metrics(rs.getLong(1), rs.getLong(2), rs.getDouble(3), rs.getDouble(4),
                        rs.getDouble(5), rs.getDouble(6), rs.getDouble(7), rs.getDouble(8), rs.getDouble(9)),
                verificationId).stream().findFirst().orElse(null);
        JsonNode evidence = json.readTree(stored.evidenceJson() == null ? "{}" : stored.evidenceJson());
        return Optional.of(new Verification(verificationId, suggestion, stored.status(), stored.failureReason(),
                h.requestedBy(), h.requestedAt(), h.startedAt(), h.finishedAt(), h.snapshotFile(),
                stored.repetitions(), stored.warmupRuns(), stored.orderSeed(), stored.synthesisSeed(),
                stored.latencyMs() == null ? null : stored.latencyMs().stripTrailingZeros().toPlainString(),
                stored.cpuLimit() == null ? null : stored.cpuLimit().stripTrailingZeros().toPlainString(),
                stored.memoryLimitMb(), stored.imageDigest(), h.queuedAhead(), runs, verdict, metrics,
                plans(evidence.path("beforePlans")), plans(evidence.path("afterPlans"))));
    }

    private static List<Plan> plans(JsonNode node) {
        List<Plan> plans = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode p : node) {
                plans.add(new Plan(p.path("label").asString(""), p.path("json").asString("")));
            }
        }
        return plans;
    }

    @Override
    public List<HistoryEntry> history(long recommendationId) {
        return jdbc.query("""
                SELECT h.old_status, h.new_status, h.changed_at, mask_full_name(u.full_name), h.reason
                FROM recommendation_status_history h
                LEFT JOIN user_account u ON u.id = h.changed_by_user_id
                WHERE h.recommendation_id = ? ORDER BY h.changed_at DESC, h.id DESC""",
                (rs, n) -> new HistoryEntry(rs.getString(1), rs.getString(2), instant(rs, "changed_at"),
                        rs.getString(4), rs.getString(5)), recommendationId);
    }

    @Override
    @Transactional
    public String decide(Decision d) {
        String target = switch (d.action()) {
            case ACCEPT -> "ACCEPTED";
            case REJECT -> "REJECTED";
            case REOPEN -> "ACCEPTED".equals(d.expectedStatus()) ? "VERIFIED" : "UNVERIFIED";
        };
        boolean allowed = switch (d.action()) {
            case ACCEPT -> "VERIFIED".equals(d.expectedStatus());
            case REJECT -> "UNVERIFIED".equals(d.expectedStatus()) || "VERIFIED".equals(d.expectedStatus());
            case REOPEN -> "ACCEPTED".equals(d.expectedStatus()) || "REJECTED".equals(d.expectedStatus());
        };
        if (!allowed) {
            throw new DecisionNotAllowedException(d.action() + " from " + d.expectedStatus());
        }
        if (d.action() == Action.ACCEPT && !"IMPROVES".equals(latestVerdict(d.recommendationId()))) {
            throw new DecisionNotAllowedException("I-08");
        }
        // the V10 triggers read these settings for the history row (who and why); SET LOCAL ends with the transaction
        jdbc.queryForObject("SELECT set_config('qopt.current_user_id', ?, true)", String.class,
                String.valueOf(d.userId()));
        jdbc.queryForObject("SELECT set_config('qopt.status_reason', ?, true)", String.class,
                d.reason() == null ? "" : d.reason());
        int updated = jdbc.update("""
                UPDATE recommendation SET status = ? WHERE project_id = ? AND id = ? AND status = ?""",
                target, d.projectId(), d.recommendationId(), d.expectedStatus());
        if (updated == 0) {
            HistoryEntry last = history(d.recommendationId()).stream().findFirst().orElse(null);
            String current = jdbc.queryForList("SELECT status FROM recommendation WHERE project_id = ? AND id = ?",
                    String.class, d.projectId(), d.recommendationId()).stream().findFirst().orElse(null);
            throw new DecisionConflictException(current, last == null ? null : last.changedBy(),
                    last == null ? null : last.changedAt());
        }
        return target;
    }

    private String latestVerdict(long recommendationId) {
        return jdbc.queryForList("""
                SELECT d.verdict FROM verification_run v JOIN verification_verdict d ON d.verification_run_id = v.id
                WHERE v.recommendation_id = ? AND v.status = 'DONE'
                ORDER BY v.finished_at DESC, v.id DESC LIMIT 1""", String.class, recommendationId)
                .stream().findFirst().orElse(null);
    }

    @Override
    public List<SuggestionRow> suggestions(long projectId, String status, String kind, String verdict) {
        return jdbc.query("""
                SELECT c.recommendation_id, c.summary, c.problem_id, c.problem_type, e.name AS endpoint, c.kind,
                       c.status, c.verdict, s.speedup, v.finished_at, c.verification_run_id
                FROM v_recommendation_overview c
                JOIN problem p ON p.id = c.problem_id
                LEFT JOIN endpoint e ON e.id = p.endpoint_id
                LEFT JOIN verification_run v ON v.id = c.verification_run_id
                LEFT JOIN v_verification_summary s ON s.verification_run_id = c.verification_run_id
                WHERE c.project_id = ?
                  AND (?::text IS NULL OR c.status = ?)
                  AND (?::text IS NULL OR c.kind = ?)
                  AND (?::text IS NULL OR c.verdict = ?)
                ORDER BY c.recommendation_id""", (rs, n) -> {
            double speedup = rs.getDouble("speedup");
            Double sp = rs.wasNull() ? null : speedup;
            long run = rs.getLong("verification_run_id");
            Long runId = rs.wasNull() ? null : run;
            return new SuggestionRow(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getString(4),
                    rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), sp,
                    instant(rs, "finished_at"), runId);
        }, projectId, status, status, kind, kind, verdict, verdict);
    }

    @Override
    public List<VerificationRow> verifications(long projectId) {
        return jdbc.query("""
                SELECT v.id, v.recommendation_id, r.summary, v.status, d.verdict, mask_full_name(u.full_name),
                       v.requested_at,
                       CASE WHEN v.finished_at IS NOT NULL
                            THEN extract(epoch FROM v.finished_at - v.started_at)::bigint END AS duration
                FROM verification_run v
                JOIN recommendation r ON r.id = v.recommendation_id
                LEFT JOIN verification_verdict d ON d.verification_run_id = v.id
                LEFT JOIN user_account u ON u.id = v.requested_by_user_id
                WHERE v.project_id = ?
                ORDER BY v.requested_at DESC, v.id DESC""", (rs, n) -> {
            long duration = rs.getLong("duration");
            Long seconds = rs.wasNull() ? null : duration;
            return new VerificationRow(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                    rs.getString(5), rs.getString(6), instant(rs, "requested_at"), seconds);
        }, projectId);
    }
}
