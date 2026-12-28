package io.github.akulebyakin.qopt.api.verification.service;

import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

/**
 * Verdict, numbers and evidence of a verification (SCR-09). {@code ratio} and the interval are after / before
 * (ADR 0006); the neutral zone and the variation limit are the fixed values of {@link VerificationRules}.
 *
 * @param planBefore {@code EXPLAIN (FORMAT JSON)} of the statement before the change, if recorded
 * @param planAfter  the same after the change, if recorded
 * @param plans      every recorded plan before with the one at the same position after (ADR 0043)
 * @param queries    the queries of one replayed request before and after (ADR 0108); empty for older results
 * @param workload   label of the replayed period; null for results before ADR 0086
 * @param saving     estimated time one recorded request or run saves; null when the change does not help
 */
public record VerificationResultView(VerificationView verification, SuggestionView suggestion, String snapshotName,
        VerdictCode verdict, double ratio, double ciLower, double ciUpper, double neutralLower, double neutralUpper,
        double baselineCv, double cvLimit, VariantStats before, VariantStats after,
        List<MeasurementView> measurements, String planBefore, String planAfter, List<PlanPair> plans,
        List<QueryChange> queries, RunConditions conditions, String workload, RunSaving saving) {

    public VerificationResultView {
        measurements = List.copyOf(measurements);
        plans = List.copyOf(plans);
        queries = List.copyOf(queries);
    }
}
