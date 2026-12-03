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
 */
public record VerificationResultView(VerificationView verification, SuggestionView suggestion, String snapshotName,
        VerdictCode verdict, double ratio, double ciLower, double ciUpper, double neutralLower, double neutralUpper,
        double baselineCv, double cvLimit, VariantStats before, VariantStats after,
        List<MeasurementView> measurements, String planBefore, String planAfter, List<PlanPair> plans,
        RunConditions conditions) {

    public VerificationResultView {
        measurements = List.copyOf(measurements);
        plans = List.copyOf(plans);
    }
}
