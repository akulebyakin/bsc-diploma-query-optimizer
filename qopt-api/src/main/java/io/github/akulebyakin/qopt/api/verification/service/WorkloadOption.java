package io.github.akulebyakin.qopt.api.verification.service;

/** A workload the Verify form offers: ID, label and the number of recorded executions. */
public record WorkloadOption(String id, String label, long requests) {
}
