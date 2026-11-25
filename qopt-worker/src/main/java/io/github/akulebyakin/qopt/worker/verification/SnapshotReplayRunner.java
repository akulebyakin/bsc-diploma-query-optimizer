package io.github.akulebyakin.qopt.worker.verification;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.akulebyakin.qopt.worker.analysis.Recommendation;
import io.github.akulebyakin.qopt.replay.FocusedStatement;
import io.github.akulebyakin.qopt.replay.IndexChange;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.replay.Verifier;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotDatabase;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;
import io.github.akulebyakin.qopt.worker.copy.CopyContainerProperties;

import org.springframework.stereotype.Component;

/**
 * Replays an index suggestion with qopt-replay: the copy is restored into a fresh container with the configured
 * limits ({@code qopt.replay.container.*}, defaults of ADR 0005), the recorded statement runs before and after the
 * index with the request's runs and seeds, and qopt-verdict decides (ADR 0006). Other kinds are refused until their
 * mapping to a replay exists (PLAN.md step 9).
 */
@Component
class SnapshotReplayRunner implements ReplayRunner {

    private final ContainerSettings container;

    SnapshotReplayRunner(CopyContainerProperties container) {
        this.container = container.toSettings();
    }

    @Override
    public VerificationResult run(ReplaySpec spec, Path snapshotFile) throws Exception {
        if (!Recommendation.CREATE_INDEX.equals(spec.kind())) {
            throw new ReplayRefusedException("the verification job replays index suggestions only; "
                    + spec.kind() + " is not supported yet");
        }
        if (spec.indexDdl() == null || spec.indexDdl().isBlank()) {
            throw new ReplayRefusedException("the suggestion has no CREATE INDEX statement");
        }
        if (spec.beforeSql() == null || spec.shapes() == null) {
            throw new ReplayRefusedException("no recorded execution of the suggestion's statement");
        }
        if (!Files.isRegularFile(snapshotFile)) {
            throw new ReplayRefusedException("database copy file not found: " + snapshotFile.getFileName());
        }
        IndexChange change = new IndexChange(spec.indexDdl(),
                List.of(new FocusedStatement(spec.beforeSql(), spec.shapes())));
        MeasurementConfig defaults = MeasurementConfig.defaults();
        MeasurementConfig measurement = new MeasurementConfig(spec.warmupRuns(), spec.repetitions(), spec.orderSeed(),
                defaults.latencyPerStatementNanos(), defaults.minRunNanos(), defaults.maxRepetitions());
        SynthesisConfig synthesis = SynthesisConfig.defaults().withSeed(spec.synthesisSeed());
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(snapshotFile, container)) {
            return new Verifier(snapshot, measurement, synthesis, VerdictConfig.defaults()).verifyIndex(change);
        }
    }
}
