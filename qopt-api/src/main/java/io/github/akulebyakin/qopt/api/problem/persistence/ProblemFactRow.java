package io.github.akulebyakin.qopt.api.problem.persistence;

/**
 * One fact of a detection by a check of the catalog (table {@code problem_fact}, ADR 0050), in display order.
 *
 * @param unit null when the value has no unit
 */
public record ProblemFactRow(String name, String label, String value, String unit) {
}
