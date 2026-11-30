package io.github.akulebyakin.qopt.scenario;

import io.github.akulebyakin.qopt.replay.IndexChange;
import io.github.akulebyakin.qopt.replay.NPlusOneChange;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;

import java.util.Objects;

/**
 * A verification scenario of schema version 1 (ADR 0026), resolved into the settings of qopt-replay and qopt-verdict;
 * members the document left out have the defaults of ADR 0005 and ADR 0006.
 *
 * @param name         label of the scenario; may be null
 * @param snapshotFile file name of the {@code pg_dump -Fc} copy in the snapshot folder of the runner
 * @param index        the index change; null for an N+1 scenario
 * @param nPlusOne     the N+1 change; null for an index scenario
 * @param sha256       SHA-256 of the document text, which identifies the scenario in a result
 */
public record Scenario(String name, String snapshotFile, IndexChange index, NPlusOneChange nPlusOne,
                       MeasurementConfig measurement, SynthesisConfig synthesis, ContainerSettings container,
                       VerdictConfig verdict, String sha256) {

    public Scenario {
        Objects.requireNonNull(snapshotFile, "snapshotFile");
        if ((index == null) == (nPlusOne == null)) {
            throw new IllegalArgumentException("a scenario has exactly one change");
        }
        Objects.requireNonNull(measurement, "measurement");
        Objects.requireNonNull(synthesis, "synthesis");
        Objects.requireNonNull(container, "container");
        Objects.requireNonNull(verdict, "verdict");
        Objects.requireNonNull(sha256, "sha256");
    }

    /** {@code CREATE_INDEX} or {@code N_PLUS_ONE_FIX}, as in the document. */
    public String kind() {
        return index != null ? "CREATE_INDEX" : "N_PLUS_ONE_FIX";
    }
}
