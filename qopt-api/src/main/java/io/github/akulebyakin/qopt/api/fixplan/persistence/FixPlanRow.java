package io.github.akulebyakin.qopt.api.fixplan.persistence;

import java.time.Instant;

/**
 * One fix of a plan with the place of its primary problem.
 *
 * @param before        load of the endpoint before the fix was added; no requests when none was recorded
 * @param codeChangedAt when the code was changed, null before
 * @param restartedAt   first start of the application after that change, null when none was seen
 */
public record FixPlanRow(long suggestionId, Instant addedAt, Instant codeChangedAt, Instant restartedAt,
        Long endpointId, Long fingerprintId, String endpoint, String className, String methodName,
        Integer lineNumber, String statement, EndpointLoad before) {
}
