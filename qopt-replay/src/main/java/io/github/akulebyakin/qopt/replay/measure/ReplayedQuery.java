package io.github.akulebyakin.qopt.replay.measure;

/**
 * A query of a workload, to tell the statements of a run apart.
 *
 * @param label its part in the workload, e.g. {@code statement 1}, {@code parent}, {@code child} or {@code batch}
 * @param sql   its text with placeholders; never a parameter value
 */
public record ReplayedQuery(String label, String sql) {
}
