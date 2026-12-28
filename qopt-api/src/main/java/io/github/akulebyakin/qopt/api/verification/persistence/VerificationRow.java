package io.github.akulebyakin.qopt.api.verification.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

/**
 * A verification as SCR-08 shows it, read in one statement.
 *
 * @param suggestionTitle   summary of the recommendation
 * @param requestedBy       masked name of the requesting user ({@code v_user_account_masked}); null if unknown
 * @param requestedByUserId the requesting user, for the "cancel own" rule
 * @param verdict           verdict once finished, otherwise null
 * @param queuedAhead       QUEUED jobs of all projects that were requested earlier (the worker takes the oldest)
 * @param progressStep      last step the worker stored while it ran (ADR 0103); null before the second step
 * @param progressRun       measured run it had reached, counted over both variants; null outside step 3
 */
public record VerificationRow(Long id, Long projectId, Long recommendationId, String suggestionTitle, Long problemId,
        VerificationStatus status, Instant requestedAt, Instant startedAt, Instant finishedAt, String requestedBy,
        Long requestedByUserId, Integer repetitions, String failureReason, VerdictCode verdict, Long queuedAhead,
        Integer progressStep, Integer progressRun) {
}
