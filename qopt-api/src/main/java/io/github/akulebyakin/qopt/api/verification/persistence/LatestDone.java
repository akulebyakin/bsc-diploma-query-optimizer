package io.github.akulebyakin.qopt.api.verification.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

/** The most recently finished (DONE) verification of a recommendation, from {@code v_verification_summary}. */
public record LatestDone(Long id, VerdictCode verdict, Double speedup, Instant finishedAt) {
}
