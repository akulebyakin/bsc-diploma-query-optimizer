package io.github.akulebyakin.qopt.worker.verification;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.replay.Evidence;
import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.replay.measure.RunRecord;
import io.github.akulebyakin.qopt.verdict.BootstrapInterval;
import io.github.akulebyakin.qopt.verdict.VerdictResult;
import tools.jackson.databind.json.JsonMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verification jobs and their evidence (US4.1, US4.2, ADR 0005 "stored evidence"; docs/database/design.md section 4):
 * a job is requested (QUEUED), claimed by a worker (RUNNING), and finished with its raw run times and verdict, or
 * set to FAILED or REFUSED with a reason. The container work happens outside any database transaction; each step
 * here is one short transaction.
 */
@Repository
public class VerificationRepository {

    private static final Logger log = LoggerFactory.getLogger(VerificationRepository.class);
    /** Advisory lock keys of the leases start here, away from any other use of advisory locks in this database. */
    private static final long LEASE_KEYS = 0x514F_5054L << 32;
    private static final int BATCH = 500;
    private static final Pattern DIGEST = Pattern.compile("sha256:[0-9a-f]{64}");
    private static final long MIB = 1024L * 1024L;

    /** What a user asks for; seeds and limits are replaced by the values the replay really used. */
    public record Request(long projectId, long recommendationId, long snapshotId, Long requestedByUserId,
                          int repetitions, int warmupRuns, long orderSeed, long synthesisSeed) {
    }

    /** A job claimed by a worker. */
    public record Claimed(long id, long projectId, long recommendationId, long snapshotId, int repetitions,
                          int warmupRuns, long orderSeed, long synthesisSeed) {
    }

    /** A job whose worker is gone, ended by {@link #failAbandoned}. */
    public record Abandoned(long id, long projectId, Duration duration) {
    }

    /** Held while a job runs; the database frees it by itself when the worker's connection ends. */
    public interface Lease extends AutoCloseable {
        @Override
        void close();
    }

    /** One stored raw run time. */
    public record Measurement(int sequenceNo, String variant, boolean warmup, long durationNanos, int statementCount) {
    }

    /** A stored verdict. */
    public record StoredVerdict(String verdict, double ratio, double ciLower, double ciUpper, double welchDf,
                                double baselineCv, boolean harmful, Double bootstrapLower, Double bootstrapUpper) {
    }

    /** A job as stored, with its measurements and verdict (null until finished). */
    public record StoredVerification(long id, long recommendationId, String status, String failureReason,
                                     int repetitions, int warmupRuns, long orderSeed, long synthesisSeed,
                                     BigDecimal latencyMs, BigDecimal cpuLimit, int memoryLimitMb, String imageDigest,
                                     String batchForm, String evidenceJson, List<Measurement> measurements,
                                     StoredVerdict verdict) {
    }

    private static final String CLAIMED_COLUMNS =
            " id, project_id, recommendation_id, snapshot_id, repetitions, warmup_runs, order_seed, synthesis_seed";
    private static final RowMapper<Claimed> CLAIMED = (rs, n) -> new Claimed(rs.getLong(1), rs.getLong(2),
            rs.getLong(3), rs.getLong(4), rs.getInt(5), rs.getInt(6), rs.getLong(7), rs.getLong(8));

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    VerificationRepository(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /**
     * Queues a verification and returns its id.
     *
     * @throws VerificationAlreadyActiveException if a verification of the recommendation is queued or running
     */
    public long request(Request r) {
        try {
            return Objects.requireNonNull(jdbc.queryForObject("""
                    INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, requested_by_user_id,
                                                  repetitions, warmup_runs, order_seed, synthesis_seed)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                    r.projectId(), r.recommendationId(), r.snapshotId(), r.requestedByUserId(), r.repetitions(),
                    r.warmupRuns(), r.orderSeed(), r.synthesisSeed()), "INSERT ... RETURNING id returned no row");
        } catch (DuplicateKeyException e) {
            if (isActiveJobViolation(e)) {
                throw new VerificationAlreadyActiveException(r.recommendationId(), e);
            }
            throw e;
        }
    }

    private static boolean isActiveJobViolation(DuplicateKeyException e) {
        Throwable cause = e.getMostSpecificCause();
        return cause instanceof SQLException sql && "23505".equals(sql.getSQLState())
                && String.valueOf(sql.getMessage()).contains("verification_run_one_active_uq");
    }

    /**
     * Claims the oldest queued job; the same as {@code claimNext(Duration.ZERO)}. Transactional itself: the call
     * below goes to {@code this}, not through the transaction proxy.
     */
    @Transactional
    public Optional<Claimed> claimNext() {
        return claimNext(Duration.ZERO);
    }

    /**
     * Claims the oldest job that has been queued for at least {@code minAge} and sets it RUNNING (the sweep of ADR
     * 0018: younger jobs are left to their {@code verification.requested} event). {@code FOR UPDATE SKIP LOCKED}: two
     * workers never claim the same job and never wait for each other.
     */
    @Transactional
    public Optional<Claimed> claimNext(Duration minAge) {
        return jdbc.query("""
                UPDATE verification_run SET status = 'RUNNING', started_at = now()
                WHERE id = (SELECT id FROM verification_run
                            WHERE status = 'QUEUED' AND requested_at <= now() - make_interval(secs => ?)
                            ORDER BY requested_at, id FOR UPDATE SKIP LOCKED LIMIT 1)
                RETURNING """ + CLAIMED_COLUMNS, CLAIMED, minAge.toMillis() / 1000.0).stream().findFirst();
    }

    /**
     * Claims the given job if it is still QUEUED and sets it RUNNING. Empty when it does not exist, is already
     * claimed (also by a transaction that has not committed yet: {@code SKIP LOCKED}) or finished, so a duplicate
     * event does nothing.
     */
    @Transactional
    public Optional<Claimed> claim(long verificationId) {
        return jdbc.query("""
                UPDATE verification_run SET status = 'RUNNING', started_at = now()
                WHERE id = (SELECT id FROM verification_run WHERE id = ? AND status = 'QUEUED'
                            FOR UPDATE SKIP LOCKED)
                RETURNING """ + CLAIMED_COLUMNS, CLAIMED, verificationId).stream().findFirst();
    }

    /** Step (2 to 4) and measured run of a RUNNING job, for the progress page (ADR 0103). */
    public void storeProgress(long verificationId, int step, Integer run) {
        jdbc.update("UPDATE verification_run SET progress_step = ?, progress_run = ? WHERE id = ? AND status = 'RUNNING'",
                step, run, verificationId);
    }

    /**
     * Marks the job as worked on: a session advisory lock on a connection of its own, taken for the whole replay
     * (ADR 0103). A worker that dies loses the connection and with it the lock.
     */
    public Lease lease(long verificationId) throws SQLException {
        Connection connection = Objects.requireNonNull(jdbc.getDataSource(), "dataSource").getConnection();
        try {
            advisory(connection, "SELECT pg_advisory_lock(?)", verificationId);
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return () -> {
            try (connection) {
                advisory(connection, "SELECT pg_advisory_unlock(?)", verificationId);
            } catch (SQLException e) {
                // the connection is gone, so the lock is too
                log.warn("Lease of verification {} not returned: {}", verificationId, e.getMessage());
            }
        };
    }

    private static void advisory(Connection connection, String sql, long verificationId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, LEASE_KEYS + verificationId);
            ps.execute();
        }
    }

    /**
     * Ends the RUNNING jobs that no worker holds a {@link #lease} on, so that they can be started again.
     *
     * @param minAge  jobs claimed later are left alone: their worker may not have taken the lease yet
     * @param ownJob  job this process is running, never ended here even if its lease was lost; null for none
     */
    @Transactional
    public List<Abandoned> failAbandoned(Duration minAge, Long ownJob, String reason) {
        List<Long> running = jdbc.queryForList("""
                SELECT id FROM verification_run
                WHERE status = 'RUNNING' AND started_at <= now() - make_interval(secs => ?) ORDER BY id""",
                Long.class, minAge.toMillis() / 1000.0);
        List<Abandoned> ended = new ArrayList<>();
        for (Long id : running) {
            if (id.equals(ownJob) || !Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT pg_try_advisory_xact_lock(?)", Boolean.class, LEASE_KEYS + id))) {
                continue;
            }
            ended.addAll(jdbc.query("""
                    UPDATE verification_run SET status = 'FAILED', failure_reason = ?, finished_at = now()
                    WHERE id = ? AND status = 'RUNNING'
                    RETURNING id, project_id, extract(epoch FROM finished_at - started_at)""",
                    (rs, n) -> new Abandoned(rs.getLong(1), rs.getLong(2),
                            Duration.ofMillis(Math.round(rs.getDouble(3) * 1000))), reason, id));
        }
        return ended;
    }

    /** Number of QUEUED jobs (partial index {@code verification_run_queue_idx}). */
    public long queueDepth() {
        Long n = jdbc.queryForObject("SELECT count(*) FROM verification_run WHERE status = 'QUEUED'", Long.class);
        return n == null ? 0 : n;
    }

    /**
     * Stores the finished replay of a RUNNING job in one transaction: the parameters the replay really used, the
     * rest of its evidence as JSON, every raw run (warm-ups included, in batches) and the verdict.
     *
     * @param batchForm form of the N+1 after-variant ({@code ANY_ARRAY} or {@code IN_LIST}); null for an index
     */
    @Transactional
    public void storeResult(long verificationId, VerificationResult result, String batchForm) {
        storeResult(verificationId, result, batchForm, null);
    }

    /**
     * As {@link #storeResult(long, VerificationResult, String)}, recording in the evidence how representative the
     * replayed parameter shapes were ({@code shapes}: executions with these shapes of all recorded ones).
     */
    public void storeResult(long verificationId, VerificationResult result, String batchForm, ReplaySpec spec) {
        Evidence e = result.evidence();
        int updated = jdbc.update("""
                UPDATE verification_run
                SET repetitions = ?, warmup_runs = ?, order_seed = ?, synthesis_seed = ?, latency_ms = ?,
                    cpu_limit = ?, memory_limit_mb = ?, image_digest = ?, batch_form = ?, evidence = ?::jsonb
                WHERE id = ? AND status = 'RUNNING'""",
                e.measurement().measuredRuns(), e.measurement().warmupRuns(), e.measurement().orderSeed(),
                e.synthesis().seed(),
                BigDecimal.valueOf(e.measurement().latencyPerStatementNanos()).movePointLeft(6)
                        .setScale(3, RoundingMode.HALF_UP),
                BigDecimal.valueOf(e.snapshot().cpusRequested()).setScale(2, RoundingMode.HALF_UP),
                (int) (e.snapshot().memoryRequested() / MIB), imageDigest(e), batchForm, evidenceJson(result, spec),
                verificationId);
        if (updated != 1) {
            throw new IllegalStateException("verification " + verificationId + " is not running");
        }
        storeMeasurements(verificationId, result.runs());
        storeVerdict(verificationId, result.verdict());
    }

    /** Raw run times in batches; {@code sequence_no} is the 1-based position in the interleaved order. */
    void storeMeasurements(long verificationId, List<RunRecord> runs) {
        jdbc.batchUpdate("""
                INSERT INTO verification_measurement (verification_run_id, sequence_no, variant, is_warmup,
                                                      duration_ns, statement_count)
                VALUES (?, ?, ?, ?, ?, ?)""", runs, BATCH, (ps, r) -> {
                    ps.setLong(1, verificationId);
                    ps.setInt(2, r.sequence() + 1);
                    ps.setString(3, r.variant().name());
                    ps.setBoolean(4, r.warmup());
                    ps.setLong(5, r.sample().wallNanos());
                    ps.setInt(6, r.sample().statements());
                });
    }

    private void storeVerdict(long verificationId, VerdictResult v) {
        BootstrapInterval bootstrap = v.bootstrap();
        jdbc.update("""
                INSERT INTO verification_verdict (verification_run_id, verdict, ratio, ci_lower, ci_upper, welch_df,
                                                  baseline_cv, harmful, bootstrap_lower, bootstrap_upper)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                verificationId, v.verdict().name(), v.ratio(), v.ciLower(), v.ciUpper(), v.welchDf(), v.baselineCv(),
                v.harmful(), bootstrap == null ? null : bootstrap.lower(), bootstrap == null ? null : bootstrap.upper());
        // the trigger verification_verdict_complete (V10) sets the job to DONE and an UNVERIFIED recommendation to
        // VERIFIED in this transaction, with a history row
    }

    /** Stops a RUNNING job with an error. */
    public void fail(long verificationId, String reason) {
        finish(verificationId, "FAILED", reason);
    }

    /** Does not run a job because a precondition failed (e.g. no snapshot, statement cannot be replayed). */
    public void refuse(long verificationId, String reason) {
        finish(verificationId, "REFUSED", reason);
    }

    private void finish(long verificationId, String status, String reason) {
        int updated = jdbc.update("""
                UPDATE verification_run
                SET status = ?, failure_reason = ?,
                    finished_at = CASE WHEN started_at IS NULL THEN NULL ELSE now() END
                WHERE id = ? AND status IN ('QUEUED', 'RUNNING')""", status, reason, verificationId);
        if (updated != 1) {
            throw new IllegalStateException("verification " + verificationId + " is not queued or running");
        }
    }

    /** Before / after comparison of a verification (v_verification_summary, V11, US5.2). */
    public record Summary(long verificationId, String status, Long beforeRuns, Double beforeMedianNanos,
                          Double beforeP95Nanos, Long afterRuns, Double afterMedianNanos, Double afterP95Nanos,
                          String verdict, Double ratio, Double speedup, Double speedupCiLower, Double speedupCiUpper) {
    }

    public Optional<Summary> summary(long verificationId) {
        return jdbc.query("""
                SELECT verification_run_id, status, before_runs, before_median_ns, before_p95_ns, after_runs,
                       after_median_ns, after_p95_ns, verdict, ratio, speedup, speedup_ci_lower, speedup_ci_upper
                FROM v_verification_summary WHERE verification_run_id = ?""",
                (rs, n) -> new Summary(rs.getLong(1), rs.getString(2), rs.getObject(3, Long.class),
                        rs.getObject(4, Double.class), rs.getObject(5, Double.class), rs.getObject(6, Long.class),
                        rs.getObject(7, Double.class), rs.getObject(8, Double.class), rs.getString(9),
                        rs.getObject(10, Double.class), rs.getObject(11, Double.class), rs.getObject(12, Double.class),
                        rs.getObject(13, Double.class)), verificationId).stream().findFirst();
    }

    public Optional<StoredVerification> find(long verificationId) {
        List<Measurement> measurements = jdbc.query("""
                SELECT sequence_no, variant, is_warmup, duration_ns, statement_count FROM verification_measurement
                WHERE verification_run_id = ? ORDER BY sequence_no""",
                (rs, n) -> new Measurement(rs.getInt(1), rs.getString(2), rs.getBoolean(3), rs.getLong(4),
                        rs.getInt(5)), verificationId);
        List<StoredVerdict> verdicts = jdbc.query("""
                SELECT verdict, ratio, ci_lower, ci_upper, welch_df, baseline_cv, harmful, bootstrap_lower,
                       bootstrap_upper
                FROM verification_verdict WHERE verification_run_id = ?""",
                (rs, n) -> new StoredVerdict(rs.getString(1), rs.getDouble(2), rs.getDouble(3), rs.getDouble(4),
                        rs.getDouble(5), rs.getDouble(6), rs.getBoolean(7), rs.getObject(8, Double.class),
                        rs.getObject(9, Double.class)), verificationId);
        return jdbc.query("""
                SELECT id, recommendation_id, status, failure_reason, repetitions, warmup_runs, order_seed,
                       synthesis_seed, latency_ms, cpu_limit, memory_limit_mb, image_digest, batch_form, evidence
                FROM verification_run WHERE id = ?""",
                (rs, n) -> new StoredVerification(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                        rs.getInt(5), rs.getInt(6), rs.getLong(7), rs.getLong(8), rs.getBigDecimal(9),
                        rs.getBigDecimal(10), rs.getInt(11), rs.getString(12), rs.getString(13), rs.getString(14),
                        measurements, verdicts.isEmpty() ? null : verdicts.get(0)),
                verificationId).stream().findFirst();
    }

    /** Digest of the pinned image ({@code postgres:18.0@sha256:...}); null if the reference carries none. */
    static String imageDigest(Evidence e) {
        Matcher m = DIGEST.matcher(String.valueOf(e.snapshot().imageReference()));
        if (m.find()) {
            return m.group();
        }
        for (String repoDigest : e.snapshot().repoDigests()) {
            Matcher r = DIGEST.matcher(repoDigest);
            if (r.find()) {
                return r.group();
            }
        }
        return null;
    }

    /**
     * The evidence that has no column of its own, as one JSON object (keys documented in docs/database/design.md
     * section 3.4).
     */
    String evidenceJson(VerificationResult result) {
        return evidenceJson(result, null);
    }

    /**
     * What an N+1 verdict depends on (ADR 0035): the batch form and size, the latency added per statement (a model
     * of the network, ADR 0005), how representative the replayed parent statement was, and the statements one
     * replayed request sends on each variant (one parameter set of the parent statement stands for one request).
     */
    static Map<String, Object> nPlusOneEvidence(Evidence e, ReplaySpec spec, String batchForm) {
        ReplaySpec.NPlusOne fix = spec.nPlusOne();
        int requests = e.statements().isEmpty() ? 0 : e.statements().getFirst().parameterSets();
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("batchForm", batchForm);
        n.put("batchSize", fix.batchSize() == null ? Integer.valueOf(0) : fix.batchSize());
        n.put("latencyPerStatementNanos", e.measurement().latencyPerStatementNanos());
        n.put("parentStatement", Map.of("executions", fix.parentShapeExecutions(),
                "recordedExecutions", fix.parentRecorded(),
                "rule", "most frequent combination of SQL text and parameter shapes of the parent fingerprint of the"
                        + " latest detection; the newest on a tie"));
        n.put("replayedRequests", requests);
        n.put("statementsPerRequest", Map.of(
                "before", requests == 0 ? 0.0 : (double) e.beforeWorkload().statements() / requests,
                "after", requests == 0 ? 0.0 : (double) e.afterWorkload().statements() / requests));
        return n;
    }

    /** {@code ANY_ARRAY} for an N+1 result (the form the job replays), null for an index. */
    static String batchFormOf(VerificationResult result) {
        return result.kind() == VerificationResult.Kind.N_PLUS_ONE
                ? SnapshotReplayRunner.N_PLUS_ONE_BATCH_FORM.name() : null;
    }

    String evidenceJson(VerificationResult result, ReplaySpec spec) {
        Evidence e = result.evidence();
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("kind", result.kind().name());
        evidence.put("change", e.change());
        evidence.put("serverSettings", e.snapshot().settings());
        evidence.put("snapshot", e.snapshot());
        evidence.put("measurement", Map.of("minRunNanos", e.measurement().minRunNanos(),
                "maxRepetitions", e.measurement().maxRepetitions(),
                "latencyPerStatementNanos", e.measurement().latencyPerStatementNanos()));
        // rowLimit, rowOffset and arrayElements: the values used where the collector records none (ADR 0005, E2E-2)
        evidence.put("synthesis", Map.of("parameterSets", e.synthesis().parameterSets(),
                "likePrefixLength", e.synthesis().likePrefixLength(), "rowLimit", e.synthesis().rowLimit(),
                "rowOffset", e.synthesis().rowOffset(), "arrayElements", e.synthesis().arrayElements()));
        if (spec != null && spec.scenarioVersionId() != null) {
            // ADR 0042: shapes, fixed values and settings come from the stored version, not from the recorded load
            evidence.put("scenarioVersionId", spec.scenarioVersionId());
        } else if (spec != null && spec.shapes() != null) {
            evidence.put("shapes", Map.of("executions", spec.shapeExecutions(),
                    "recordedExecutions", spec.recordedExecutions(),
                    "rule", "most frequent combination of parameter shapes of the statement; the newest on a tie"));
        }
        if (spec != null && spec.nPlusOne() != null) {
            evidence.put("nPlusOne", nPlusOneEvidence(e, spec, batchFormOf(result)));
        }
        if (spec != null && spec.snapshotFile() != null) {
            // ADR 0026: the same replay as a scenario document, to rerun headless with qopt-scenario
            evidence.put("scenario", ScenarioExport.of(spec, result));
        }
        evidence.put("repetitionsPerRun", e.repetitions());
        evidence.put("calibrationNanos", e.calibrationNanos());
        evidence.put("emptyQueryNanos", e.emptyQueryNanos());
        evidence.put("order", e.order());
        evidence.put("beforeDatabase", e.beforeDatabase());
        evidence.put("afterDatabase", e.afterDatabase());
        evidence.put("statements", e.statements());
        evidence.put("beforeWorkload", e.beforeWorkload());
        evidence.put("afterWorkload", e.afterWorkload());
        evidence.put("beforePlans", e.beforePlans());
        evidence.put("afterPlans", e.afterPlans());
        evidence.put("beforeQueries", e.beforeQueries());
        evidence.put("afterQueries", e.afterQueries());
        evidence.put("notes", e.notes());
        evidence.put("startedAt", e.startedAt());
        evidence.put("finishedAt", e.finishedAt());
        evidence.put("verdictConfig", result.verdict().config());
        evidence.put("bootstrap", result.verdict().bootstrap());
        return json.writeValueAsString(evidence);
    }
}
