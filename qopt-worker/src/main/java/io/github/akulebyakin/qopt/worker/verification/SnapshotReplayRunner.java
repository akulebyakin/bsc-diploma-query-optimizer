package io.github.akulebyakin.qopt.worker.verification;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import io.github.akulebyakin.qopt.replay.BatchWriteChange;
import io.github.akulebyakin.qopt.replay.FocusedStatement;
import io.github.akulebyakin.qopt.replay.IndexChange;
import io.github.akulebyakin.qopt.replay.NPlusOneChange;
import io.github.akulebyakin.qopt.replay.ReplayProgress;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.replay.Verifier;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.params.ColumnInference;
import io.github.akulebyakin.qopt.replay.params.ParameterBinding;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotDatabase;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.BatchForm;
import io.github.akulebyakin.qopt.scenario.InvalidScenarioException;
import io.github.akulebyakin.qopt.scenario.Scenario;
import io.github.akulebyakin.qopt.scenario.ScenarioReader;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;
import io.github.akulebyakin.qopt.worker.analysis.NPlusOneAdvisor;
import io.github.akulebyakin.qopt.worker.analysis.Recommendation;
import io.github.akulebyakin.qopt.worker.copy.CopyContainerProperties;

import org.springframework.stereotype.Component;

/**
 * Replays a suggestion with qopt-replay: the copy is restored into a fresh container with the configured limits
 * ({@code qopt.replay.container.*}, defaults of ADR 0005), the workload runs before and after the change with the
 * request's runs, seeds and per-statement latency, and qopt-verdict decides (ADR 0006).
 *
 * <ul>
 *   <li>{@code CREATE_INDEX}: the recorded statement before and after the index.</li>
 *   <li>{@code N_PLUS_ONE_FIX} (ADR 0035): the recorded parent statement, then one child statement per id it
 *   returns (before) or batch statements of the form Hibernate emits for {@code @BatchSize} on PostgreSQL,
 *   {@code = any (?)} with at most the fix's batch size of ids each (after).</li>
 *   <li>{@code BATCH_WRITE} (ADR 0066): the problem's single-row INSERT, the fix's rows written one statement each
 *   (before) and as one JDBC batch (after), every run rolled back.</li>
 * </ul>
 * Other kinds are refused. A job with a stored scenario version (ADR 0042) runs that document instead, after checking
 * that its change is the one derived here; its measurement, synthesis, container and verdict settings, parameter
 * shapes and fixed values are used.
 */
@Component
class SnapshotReplayRunner implements ReplayRunner {

    /** The form of the batch statement: Hibernate 6.6 and 7 send {@code = any (?)} on PostgreSQL. */
    static final BatchForm N_PLUS_ONE_BATCH_FORM = BatchForm.ANY_ARRAY;

    private final ContainerSettings container;

    SnapshotReplayRunner(CopyContainerProperties container) {
        this.container = container.toSettings();
    }

    @Override
    public VerificationResult run(ReplaySpec spec, Path snapshotFile, ReplayProgress progress)
            throws Exception {
        if (spec.scenarioDocument() != null) {
            return runScenario(spec, snapshotFile, progress);
        }
        if (Recommendation.CREATE_INDEX.equals(spec.kind())) {
            return runIndex(spec, snapshotFile, progress);
        }
        if (Recommendation.N_PLUS_ONE_FIX.equals(spec.kind())) {
            return runNPlusOne(spec, snapshotFile, progress);
        }
        if (Recommendation.BATCH_WRITE.equals(spec.kind())) {
            return runBatchWrite(spec, snapshotFile, progress);
        }
        throw new ReplayRefusedException("the verification job replays index, N+1 and batch write suggestions only; "
                + spec.kind() + " is not supported yet");
    }

    private VerificationResult runIndex(ReplaySpec spec, Path snapshotFile, ReplayProgress progress)
            throws Exception {
        if (spec.indexDdl() == null || spec.indexDdl().isBlank()) {
            throw new ReplayRefusedException("the suggestion has no CREATE INDEX statement");
        }
        if (spec.beforeSql() == null || spec.shapes() == null) {
            throw new ReplayRefusedException("no recorded execution of the suggestion's statement");
        }
        requireFile(snapshotFile);
        IndexChange change = new IndexChange(spec.indexDdl(),
                List.of(new FocusedStatement(spec.beforeSql(), spec.shapes())));
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(snapshotFile, container)) {
            return verifier(snapshot, spec, progress).verifyIndex(change);
        }
    }

    /** ADR 0066: the problem's INSERT, its rows written one by one and as one batch, every run rolled back. */
    private VerificationResult runBatchWrite(ReplaySpec spec, Path snapshotFile, ReplayProgress progress)
            throws Exception {
        if (spec.beforeSql() == null || spec.batchRows() == null) {
            throw new ReplayRefusedException("the batch write suggestion has no statement or row count");
        }
        BatchWriteChange change = new BatchWriteChange(spec.beforeSql(), spec.batchRows());
        requireFile(snapshotFile);
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(snapshotFile, container)) {
            return verifier(snapshot, spec, progress).verifyBatchWrite(change);
        }
    }

    private VerificationResult runNPlusOne(ReplaySpec spec, Path snapshotFile, ReplayProgress progress)
            throws Exception {
        NPlusOneChange change = nPlusOneChange(spec);
        requireFile(snapshotFile);
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(snapshotFile, container)) {
            return verifier(snapshot, spec, progress).verifyNPlusOne(change);
        }
    }

    /**
     * The replayable form of a stored N+1 fix; refused when the worker found the {@code IN} rewrite unsafe (the
     * stored note says why) or when no parent statement was recorded.
     */
    static NPlusOneChange nPlusOneChange(ReplaySpec spec) {
        ReplaySpec.NPlusOne fix = spec.nPlusOne();
        if (fix == null) {
            throw new ReplayRefusedException("the N+1 suggestion has no stored fix");
        }
        if (spec.beforeSql() == null) {
            throw new ReplayRefusedException("no recorded execution of the suggestion's statement");
        }
        if (fix.afterSqlTemplate() == null) {
            throw new ReplayRefusedException(fix.afterSqlNote() == null ? "the N+1 suggestion has no batch statement"
                    : fix.afterSqlNote());
        }
        if (fix.idsPerRun() == null && (fix.parentSql() == null || fix.parentShapes() == null)) {
            throw new ReplayRefusedException("no recorded parent statement of the repeated statement: the N+1 replay"
                    + " runs the parent statement to read the ids");
        }
        String marker = " in (" + NPlusOneAdvisor.IDS_MARKER + ")";
        int at = fix.afterSqlTemplate().indexOf(marker);
        if (at < 0) {
            throw new ReplayRefusedException("the stored batch statement has no " + marker.strip() + " list");
        }
        String batch = fix.afterSqlTemplate().substring(0, at) + " = any (?)"
                + fix.afterSqlTemplate().substring(at + marker.length());
        if (fix.idsPerRun() != null) {
            return byId(spec, batch);
        }
        return new NPlusOneChange(new FocusedStatement(fix.parentSql(), fix.parentShapes()),
                NPlusOneChange.ParentKey.foreignKey(fix.childTable(), fix.fkColumn(), fix.parentTable()),
                spec.beforeSql(), batch, N_PLUS_ONE_BATCH_FORM, fix.batchSize() == null ? 0 : fix.batchSize());
    }

    /**
     * Rows loaded by their own id (ADR 0098) have no parent statement. The ids come from a short read of the primary
     * key, from an id that the copy holds on; both variants run it, so it does not favour one of them.
     */
    private static NPlusOneChange byId(ReplaySpec spec, String batch) {
        ReplaySpec.NPlusOne fix = spec.nPlusOne();
        if (spec.shapes() == null) {
            throw new ReplayRefusedException("no recorded execution of the suggestion's statement");
        }
        if (!(ColumnInference.infer(spec.beforeSql()).bindings().getFirst() instanceof ParameterBinding.Column id)) {
            throw new ReplayRefusedException("the id of the suggestion's statement is not compared with a column");
        }
        String key = id.column().quotedColumn();
        String table = id.column().quotedTable();
        String ids = "select " + key + " from " + table + " where " + key + " >= ? order by " + key + " limit "
                + fix.idsPerRun();
        return new NPlusOneChange(new FocusedStatement(ids, spec.shapes()),
                NPlusOneChange.ParentKey.label(fix.fkColumn()), spec.beforeSql(), batch, N_PLUS_ONE_BATCH_FORM, 0);
    }

    private VerificationResult runScenario(ReplaySpec spec, Path snapshotFile, ReplayProgress progress)
            throws Exception {
        Scenario scenario = storedScenario(spec);
        requireFile(snapshotFile);
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(snapshotFile, scenario.container())) {
            Verifier verifier = new Verifier(snapshot, scenario.measurement(), scenario.synthesis(),
                    scenario.verdict(), progress);
            return scenario.index() != null ? verifier.verifyIndex(scenario.index())
                    : verifier.verifyNPlusOne(scenario.nPlusOne());
        }
    }

    /**
     * The stored version, read with the reader of the headless runner and refused when it is no longer valid or when
     * its change differs from the suggestion's (ADR 0042: a verdict must be evidence for this suggestion).
     */
    static Scenario storedScenario(ReplaySpec spec) {
        Scenario scenario;
        try {
            scenario = ScenarioReader.read(spec.scenarioDocument());
        } catch (InvalidScenarioException e) {
            throw new ReplayRefusedException("stored scenario version " + spec.scenarioVersionId() + " is not valid: "
                    + String.join("; ", e.problems()));
        }
        List<String> differences = differences(scenario, spec);
        if (!differences.isEmpty()) {
            throw new ReplayRefusedException("stored scenario version " + spec.scenarioVersionId()
                    + " describes another change than the suggestion: " + String.join("; ", differences));
        }
        return scenario;
    }

    /** What differs between the scenario's change and the change derived from the suggestion. */
    static List<String> differences(Scenario scenario, ReplaySpec spec) {
        List<String> out = new ArrayList<>();
        if (!scenario.kind().equals(spec.kind())) {
            out.add("kind " + scenario.kind() + " instead of " + spec.kind());
            return out;
        }
        if (scenario.index() != null) {
            if (!scenario.index().ddl().equals(spec.indexDdl())) {
                out.add("index DDL");
            }
            if (scenario.index().statements().stream().anyMatch(s -> !s.sql().equals(spec.beforeSql()))) {
                out.add("replayed statement");
            }
            return out;
        }
        NPlusOneChange expected = nPlusOneChange(spec);
        NPlusOneChange actual = scenario.nPlusOne();
        if (!actual.childSql().equals(expected.childSql())) {
            out.add("child statement");
        }
        if (!actual.parent().sql().equals(expected.parent().sql())) {
            out.add("parent statement");
        }
        if (!Objects.equals(actual.parentKey(), expected.parentKey())) {
            out.add("parent key");
        }
        if (actual.batchForm() != expected.batchForm()) {
            out.add("batch form");
        }
        if (actual.batchSize() != expected.batchSize()) {
            out.add("batch size");
        }
        return out;
    }

    private static Verifier verifier(SnapshotDatabase snapshot, ReplaySpec spec, ReplayProgress progress) {
        MeasurementConfig defaults = MeasurementConfig.defaults();
        MeasurementConfig measurement = new MeasurementConfig(spec.warmupRuns(), spec.repetitions(), spec.orderSeed(),
                spec.latencyNanos(), defaults.minRunNanos(), defaults.maxRepetitions());
        SynthesisConfig synthesis = SynthesisConfig.defaults().withSeed(spec.synthesisSeed());
        return new Verifier(snapshot, measurement, synthesis, VerdictConfig.defaults(), progress);
    }

    private static void requireFile(Path snapshotFile) {
        if (!Files.isRegularFile(snapshotFile)) {
            throw new ReplayRefusedException("database copy file not found: " + snapshotFile.getFileName());
        }
    }
}
