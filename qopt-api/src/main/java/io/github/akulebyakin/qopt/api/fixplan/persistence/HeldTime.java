package io.github.akulebyakin.qopt.api.fixplan.persistence;

/**
 * How long the runs of an endpoint kept a database connection (ADR 0098).
 *
 * @param runs      recorded runs
 * @param longHolds runs that kept it for a second or longer, as the check of held connections counts them
 * @param medianNs  median of all runs; 0 below 0.1 s, which the collector does not report
 * @param maxNs     longest of them
 */
public record HeldTime(long runs, long longHolds, long medianNs, long maxNs) {
}
