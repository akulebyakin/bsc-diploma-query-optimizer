package io.github.akulebyakin.qopt.api.verification.service;

import java.util.Optional;

import io.github.akulebyakin.qopt.api.verification.persistence.RunCost;
import io.github.akulebyakin.qopt.commons.reference.EndpointKind;

/**
 * Estimated time that one recorded request or background run saves (ADR 0086): its recorded time in the statement,
 * shortened by the measured ratio.
 *
 * @param endpoint   name of the endpoint or the background work
 * @param unit       {@code request} or {@code run}
 * @param savedMs    time saved per run
 * @param databaseMs mean time in the database per run before the change
 */
public record RunSaving(String endpoint, String unit, double savedMs, double databaseMs) {

    private static final double NANOS_PER_MILLI = 1_000_000.0;

    /** Empty unless the statement gets faster; {@code ratio} is after / before. */
    static Optional<RunSaving> of(RunCost cost, double ratio) {
        if (ratio >= 1) {
            return Optional.empty();
        }
        return Optional.of(new RunSaving(cost.endpoint(), EndpointKind.unitOf(cost.endpoint()),
                cost.statementNs() * (1 - ratio) / NANOS_PER_MILLI, cost.databaseNs() / NANOS_PER_MILLI));
    }
}
