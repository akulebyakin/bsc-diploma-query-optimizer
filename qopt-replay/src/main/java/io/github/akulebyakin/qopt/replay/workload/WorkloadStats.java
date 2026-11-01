package io.github.akulebyakin.qopt.replay.workload;

/**
 * What one workload execution did.
 *
 * @param statements      statements sent
 * @param childStatements for an N+1 workload, the child statements among them; 0 otherwise
 * @param rows            rows read from all result sets
 * @param keysDigest      for an N+1 workload, SHA-256 of the child ids taken from the parent result; {@code null} otherwise
 */
public record WorkloadStats(int statements, int childStatements, long rows, String keysDigest) {
}
