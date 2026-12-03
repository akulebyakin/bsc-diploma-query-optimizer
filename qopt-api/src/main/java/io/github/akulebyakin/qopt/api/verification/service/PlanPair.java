package io.github.akulebyakin.qopt.api.verification.service;

/**
 * The i-th recorded plan before the change with the i-th after it (ADR 0043). A side without a plan is null.
 *
 * @param label     the before-label, or {@code before -> after} when the labels differ (an N+1 child and batch)
 * @param sqlBefore statement explained before the change
 * @param sqlAfter  statement explained after the change
 * @param before    {@code EXPLAIN (FORMAT JSON)} before the change
 * @param after     {@code EXPLAIN (FORMAT JSON)} after the change
 */
public record PlanPair(String label, String sqlBefore, String sqlAfter, String before, String after) {
}
