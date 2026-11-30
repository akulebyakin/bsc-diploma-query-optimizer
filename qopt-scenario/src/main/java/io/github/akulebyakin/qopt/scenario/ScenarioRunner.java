package io.github.akulebyakin.qopt.scenario;

import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.replay.Verifier;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotDatabase;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Runs a scenario headless (ADR 0026): restores its copy into a fresh container with the scenario's limits and replays
 * the change with the same engine as the verification job (qopt-replay, ADR 0005) and the same verdict (qopt-verdict,
 * ADR 0006). Needs Docker.
 */
public final class ScenarioRunner {

    private ScenarioRunner() {
    }

    /**
     * @param snapshots folder that holds the scenario's copy
     * @throws ReplayRefusedException if the copy is missing or the change cannot be replayed honestly
     * @throws Exception              for any other failure of the run (container, database)
     */
    public static VerificationResult run(Scenario scenario, Path snapshots) throws Exception {
        Path file = snapshots.resolve(scenario.snapshotFile()).normalize();
        if (!file.startsWith(snapshots.normalize()) || !Files.isRegularFile(file)) {
            throw new ReplayRefusedException("database copy file not found: " + scenario.snapshotFile());
        }
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(file, scenario.container())) {
            Verifier verifier = new Verifier(snapshot, scenario.measurement(), scenario.synthesis(), scenario.verdict());
            return scenario.index() != null ? verifier.verifyIndex(scenario.index())
                    : verifier.verifyNPlusOne(scenario.nPlusOne());
        }
    }
}
