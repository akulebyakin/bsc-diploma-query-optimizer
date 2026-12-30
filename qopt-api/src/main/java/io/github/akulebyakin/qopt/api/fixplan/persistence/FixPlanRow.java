package io.github.akulebyakin.qopt.api.fixplan.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/**
 * One fix of a plan with the place of its primary problem.
 *
 * @param suggestionId  null when the problem has only advice
 * @param subject       what the finding is about, null when unknown
 * @param advice        how to fix it, from the check that found the problem; null for N+1 and full scan
 * @param before        load of the endpoint before the fix was added; no requests when none was recorded
 * @param heldBefore    how long the endpoint kept a connection then; null for every other type of problem
 * @param codeChangedAt when the code was changed, null before
 * @param firstStart    first start of the application after that change, null when none was seen
 * @param restartedAt   its latest start after that change, null when none was seen
 * @param reportsStarts whether the platform has ever seen a start of this application
 * @param codeChangedBy masked name of who said it, or who started the pull request; null when the account is gone
 * @param pullNumber    the merged pull request that brought the fix, null when the code was changed another way
 * @param fixedAt       when it was first seen to work live, null before; then {@code after} and {@code heldAfter} are
 *                      the numbers of that moment
 */
public record FixPlanRow(long id, long problemId, Long suggestionId, ProblemType type, String subject,
        String scannedTable, String scanFilter, Instant addedAt, Instant codeChangedAt, Instant firstStart,
        Instant restartedAt, Long endpointId, Long fingerprintId, String endpoint, String className, String methodName,
        Integer lineNumber, String statement, String advice, EndpointLoad before, HeldTime heldBefore,
        boolean reportsStarts, String codeChangedBy, Integer pullNumber, String pullUrl, Instant fixedAt,
        EndpointLoad after, HeldTime heldAfter) {

    /** Only another start can have taken the fix out of the running code. */
    public boolean startedAgain() {
        return restartedAt != null && restartedAt.isAfter(firstStart);
    }
}
