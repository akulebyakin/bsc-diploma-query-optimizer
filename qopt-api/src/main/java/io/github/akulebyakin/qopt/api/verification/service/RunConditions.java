package io.github.akulebyakin.qopt.api.verification.service;

/**
 * Conditions of the replay as the worker recorded them (ADR 0005, "Conditions of the run"); {@code scenarioVersionId}
 * is the stored scenario it ran (ADR 0042), null for the defaults.
 */
public record RunConditions(int warmupRuns, double cpuLimit, int memoryLimitMb, double latencyMs, long orderSeed,
        long synthesisSeed, String imageDigest, Long scenarioVersionId) {
}
