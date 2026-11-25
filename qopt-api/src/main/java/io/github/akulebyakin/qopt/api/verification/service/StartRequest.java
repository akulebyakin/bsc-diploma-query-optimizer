package io.github.akulebyakin.qopt.api.verification.service;

/** A validated request to verify a suggestion (repetitions within the limits of {@link VerificationRules}). */
public record StartRequest(long snapshotId, String workloadId, int repetitions) {
}
