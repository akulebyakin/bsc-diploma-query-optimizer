package io.github.akulebyakin.qopt.api.verification.service;

import java.util.List;

/** Prefilled values of the Verify form (SCR-07). */
public record VerificationOptions(List<WorkloadOption> workloads, List<SnapshotOption> snapshots,
        int defaultRepetitions, int minRepetitions, int maxRepetitions) {

    public VerificationOptions {
        workloads = List.copyOf(workloads);
        snapshots = List.copyOf(snapshots);
    }
}
