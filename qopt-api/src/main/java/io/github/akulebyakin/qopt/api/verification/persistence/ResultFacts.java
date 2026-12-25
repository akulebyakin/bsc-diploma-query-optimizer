package io.github.akulebyakin.qopt.api.verification.persistence;

import java.math.BigDecimal;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

/**
 * Verdict, before and after statistics ({@code v_verification_summary}) and conditions of a verification that has a
 * verdict, read in one statement; {@code scenarioVersionId} is the stored scenario it ran (ADR 0042), null without.
 * {@code requestsPerRun} is what the view divided the times by (ADR 0074);
 * {@code workloadPeriod} is null for jobs before ADR 0084.
 */
public record ResultFacts(String snapshotFileName, Integer warmupRuns, BigDecimal cpuLimit, Integer memoryLimitMb,
        BigDecimal latencyMs, Long orderSeed, Long synthesisSeed, String imageDigest, VerdictCode verdict,
        Double ratio, Double ciLower, Double ciUpper, Double baselineCv, Double beforeMedianNs, Double beforeP95Ns,
        BigDecimal beforeAvgStatements, Double afterMedianNs, Double afterP95Ns, BigDecimal afterAvgStatements,
        Map<String, Object> evidence, Long scenarioVersionId, Integer requestsPerRun,
        String workloadPeriod) {

    public ResultFacts {
        evidence = evidence == null ? Map.of() : evidence;
    }
}
