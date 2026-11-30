package io.github.akulebyakin.qopt.api.verification.service;

/**
 * A validated request to verify a suggestion (repetitions within the limits of {@link VerificationRules}).
 *
 * @param scenarioVersionId stored scenario version of the suggestion to run (ADR 0042); null for the defaults
 */
public record StartRequest(long snapshotId, String workloadId, int repetitions, Long scenarioVersionId) {
}
