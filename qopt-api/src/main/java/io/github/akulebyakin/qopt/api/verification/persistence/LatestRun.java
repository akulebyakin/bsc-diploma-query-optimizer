package io.github.akulebyakin.qopt.api.verification.persistence;

import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

/** The most recently requested verification of a recommendation. */
public record LatestRun(Long id, VerificationStatus status) {
}
