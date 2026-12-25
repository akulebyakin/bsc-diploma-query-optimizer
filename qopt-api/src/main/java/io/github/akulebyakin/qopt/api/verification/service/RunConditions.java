package io.github.akulebyakin.qopt.api.verification.service;

import java.util.List;

/**
 * Conditions of the replay as the worker recorded them (ADR 0005, "Conditions of the run"); {@code scenarioVersionId}
 * is the stored scenario it ran (ADR 0042), null for the defaults.
 *
 * @param requestsPerRun requests one measured run repeats; every shown time is already divided by it (ADR 0074)
 * @param copyVersion    PostgreSQL version the database copy comes from; null when not recorded
 * @param serverVersion  PostgreSQL version the replay ran on; null when not recorded
 * @param emptyQueryMs   time of an empty query on the copy; null when not recorded
 * @param notes          caveats of the replay
 */
public record RunConditions(int warmupRuns, double cpuLimit, int memoryLimitMb, double latencyMs, long orderSeed,
        long synthesisSeed, String imageDigest, Long scenarioVersionId, int requestsPerRun, String copyVersion,
        String serverVersion, Double emptyQueryMs, List<String> notes) {

    public RunConditions {
        notes = List.copyOf(notes);
    }
}
