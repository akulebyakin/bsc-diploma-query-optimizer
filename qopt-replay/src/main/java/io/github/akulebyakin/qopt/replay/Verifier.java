package io.github.akulebyakin.qopt.replay;

import io.github.akulebyakin.qopt.replay.measure.Measurement;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.measure.MeasurementRunner;
import io.github.akulebyakin.qopt.replay.measure.Variant;
import io.github.akulebyakin.qopt.replay.params.ParameterSynthesizer;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.params.SynthesizedStatement;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotDatabase;
import io.github.akulebyakin.qopt.replay.workload.FocusedWorkload;
import io.github.akulebyakin.qopt.replay.workload.JdbcRunExecutor;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload;
import io.github.akulebyakin.qopt.replay.workload.Workload;
import io.github.akulebyakin.qopt.replay.workload.WorkloadStats;
import io.github.akulebyakin.qopt.verdict.VerdictCalculator;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;
import io.github.akulebyakin.qopt.verdict.VerdictResult;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Verifies recommendations on a {@link SnapshotDatabase} (US4.1): two variant databases cloned from the template, the
 * change applied to the after-variant, the workload replayed under the protocol of ADR 0005, and the verdict of ADR
 * 0006. The caller owns the snapshot database and closes it after the job.
 */
public final class Verifier {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private final SnapshotDatabase snapshot;
    private final MeasurementConfig measurement;
    private final SynthesisConfig synthesis;
    private final VerdictConfig verdict;

    public Verifier(SnapshotDatabase snapshot, MeasurementConfig measurement, SynthesisConfig synthesis, VerdictConfig verdict) {
        if (measurement.measuredRuns() < verdict.minRuns()) {
            throw new IllegalArgumentException("measuredRuns below the verdict's minRuns");
        }
        this.snapshot = snapshot;
        this.measurement = measurement;
        this.synthesis = synthesis;
        this.verdict = verdict;
    }

    public VerificationResult verifyIndex(IndexChange change) throws SQLException {
        Instant started = Instant.now();
        String[] names = variantNames();
        snapshot.createVariant(names[0]);
        snapshot.createVariant(names[1]);
        try (Connection before = snapshot.connect(names[0]); Connection after = snapshot.connect(names[1])) {
            List<SynthesizedStatement> statements = new ArrayList<>();
            for (FocusedStatement s : change.statements()) {
                statements.add(ParameterSynthesizer.synthesize(before, s, synthesis));
            }
            try (Statement st = after.createStatement()) {
                st.execute(change.ddl());
            }
            analyze(before);
            analyze(after);
            Workload workload = new FocusedWorkload(statements);
            List<StatementEvidence> statementEvidence = new ArrayList<>();
            for (int i = 0; i < statements.size(); i++) {
                statementEvidence.add(evidenceOf(statements.get(i), change.statements().get(i)));
            }
            List<String> notes = new ArrayList<>();
            return measure(VerificationResult.Kind.INDEX, names, before, workload, after, workload, change.ddl(),
                    statementEvidence, notes, started, (b, a) -> {
                        if (b.rows() != a.rows()) {
                            notes.add("row count differs between variants (" + b.rows() + " vs " + a.rows()
                                    + "); check for LIMIT without ORDER BY");
                        }
                    });
        }
    }

    public VerificationResult verifyNPlusOne(NPlusOneChange change) throws SQLException {
        Instant started = Instant.now();
        String[] names = variantNames();
        snapshot.createVariant(names[0]);
        snapshot.createVariant(names[1]);
        try (Connection before = snapshot.connect(names[0]); Connection after = snapshot.connect(names[1])) {
            SynthesizedStatement parent = ParameterSynthesizer.synthesize(before, change.parent(), synthesis);
            Workload w0 = new NPlusOneWorkload(parent, change.parentKeyColumn(), change.childSql(),
                    change.batchSqlTemplate(), change.batchForm(), NPlusOneWorkload.Mode.BEFORE);
            Workload w1 = new NPlusOneWorkload(parent, change.parentKeyColumn(), change.childSql(),
                    change.batchSqlTemplate(), change.batchForm(), NPlusOneWorkload.Mode.AFTER);
            String description = "before: one child statement per parent row: " + change.childSql()
                    + " | after (" + change.batchForm() + "): one statement per parent execution: "
                    + change.batchSqlTemplate();
            return measure(VerificationResult.Kind.N_PLUS_ONE, names, before, w0, after, w1, description,
                    List.of(evidenceOf(parent, change.parent())),
                    new ArrayList<>(), started, (b, a) -> {
                        if (!b.keysDigest().equals(a.keysDigest()) || b.rows() != a.rows()) {
                            throw new IllegalStateException("N+1 variants read different ids or rows: " + b + " vs " + a);
                        }
                    });
        }
    }

    private interface ProbeCheck {
        void check(WorkloadStats before, WorkloadStats after);
    }

    private VerificationResult measure(VerificationResult.Kind kind, String[] names, Connection beforeConn, Workload beforeWorkload,
                                       Connection afterConn, Workload afterWorkload, String change,
                                       List<StatementEvidence> statements, List<String> notes, Instant started,
                                       ProbeCheck check) throws SQLException {
        JdbcRunExecutor before = new JdbcRunExecutor(beforeConn, beforeWorkload, measurement.latencyPerStatementNanos());
        JdbcRunExecutor after = new JdbcRunExecutor(afterConn, afterWorkload, measurement.latencyPerStatementNanos());
        WorkloadStats beforeStats;
        WorkloadStats afterStats;
        List<Workload.Plan> beforePlans;
        List<Workload.Plan> afterPlans;
        try {
            beforeStats = before.probe();
            afterStats = after.probe();
            beforePlans = before.explain();
            afterPlans = after.explain();
        } catch (SQLException e) {
            if (isConnectionFailure(e, beforeConn, afterConn)) {
                throw e;
            }
            throw new ReplayRefusedException("workload failed on the snapshot: " + e.getMessage(), e);
        }
        check.check(beforeStats, afterStats);
        Measurement m;
        try {
            m = MeasurementRunner.run(before, after, measurement);
        } catch (SQLException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        VerdictResult result = VerdictCalculator.evaluate(m.millis(Variant.BEFORE), m.millis(Variant.AFTER), verdict);
        List<String> allNotes = new ArrayList<>(snapshot.evidence().notes());
        allNotes.addAll(m.notes());
        allNotes.addAll(notes);
        Evidence evidence = new Evidence(snapshot.evidence(), measurement, synthesis, m.repetitions(),
                m.calibrationNanos(), m.order(), names[0], names[1], change, statements, beforeStats, afterStats,
                beforePlans, afterPlans, allNotes, started, Instant.now());
        return new VerificationResult(kind, m.runs(), result, evidence);
    }

    private static StatementEvidence evidenceOf(SynthesizedStatement s, FocusedStatement source) {
        Map<Integer, String> fixed = new TreeMap<>();
        source.fixedValues().forEach((k, v) -> fixed.put(k, String.valueOf(v)));
        return new StatementEvidence(s.sql(), s.parameterSets().size(), s.bindings(), s.notes(), s.valuesDigest(), fixed);
    }

    /** SQLSTATE class 08 or a closed connection: an infrastructure failure, not a property of the workload. */
    private static boolean isConnectionFailure(SQLException e, Connection... connections) throws SQLException {
        if (e.getSQLState() != null && e.getSQLState().startsWith("08")) {
            return true;
        }
        for (Connection c : connections) {
            if (c.isClosed()) {
                return true;
            }
        }
        return false;
    }

    private static void analyze(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("analyze");
        }
    }

    private static String[] variantNames() {
        int n = SEQUENCE.incrementAndGet();
        return new String[] {"v" + n + "_before", "v" + n + "_after"};
    }
}
