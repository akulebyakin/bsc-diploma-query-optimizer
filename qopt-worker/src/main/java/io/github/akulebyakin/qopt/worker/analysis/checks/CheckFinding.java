package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.List;

import io.github.akulebyakin.qopt.worker.analysis.Problem;
import io.github.akulebyakin.qopt.worker.analysis.Recommendation;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

/**
 * One finding of a check of the catalog (ADR 0050, {@code docs/checks/README.md}); the analysis stores it as a problem
 * with {@link Problem.Generic} evidence. Checks of batch 1 give advice only: their fix is a configuration or code
 * change that the replay cannot measure, or a rewrite whose after-variant is not built yet, so no suggestion is stored.
 *
 * @param type                problem type code (reference table {@code problem_type})
 * @param endpoint            endpoint of the statement, null when the finding is not tied to one
 * @param fingerprint         fingerprint of the statement the problem is attached to
 * @param sql                 normalized SQL of that statement
 * @param calls               executions counted by the check
 * @param durationNanos       time of those executions
 * @param shareOfEndpointTime {@code durationNanos} divided by the time of all statements of the endpoint;
 *                            null when the finding has no endpoint, so nothing was measured
 * @param subject             see {@link Problem.Generic#subject()}
 * @param facts               evidence in display order; the last facts are {@code advice} and, without a
 *                            suggestion, {@code no_suggestion_reason}
 * @param suggestion          a suggestion the verification can replay (C05 on a single-row INSERT: {@code BATCH_WRITE},
 *                            ADR 0066); null for advice only
 */
public record CheckFinding(
        String type,
        String endpoint,
        String fingerprint,
        String sql,
        long calls,
        long durationNanos,
        Double shareOfEndpointTime,
        StatementRow.Location location,
        String subject,
        List<Problem.Fact> facts,
        Recommendation suggestion) {

    public CheckFinding {
        facts = List.copyOf(facts);
    }

    /** Advice only. */
    public CheckFinding(String type, String endpoint, String fingerprint, String sql, long calls, long durationNanos,
                        Double shareOfEndpointTime, StatementRow.Location location, String subject,
                        List<Problem.Fact> facts) {
        this(type, endpoint, fingerprint, sql, calls, durationNanos, shareOfEndpointTime, location, subject, facts,
                null);
    }

    /**
     * The finding of one of several services of a project (ADR 0098): the service is a fact, and part of the subject, so
     * that the same finding of two services is two problems.
     */
    public CheckFinding ofService(String service) {
        List<Problem.Fact> named = new ArrayList<>(facts);
        named.addFirst(Problem.Fact.of("service", "Service", service));
        return new CheckFinding(type, endpoint, fingerprint, sql, calls, durationNanos, shareOfEndpointTime, location,
                service + ": " + (subject == null ? fingerprint : subject), named, suggestion);
    }

    /** The finding as an open problem. */
    public Problem toProblem() {
        return new Problem(null, type, Problem.OPEN, endpoint, fingerprint, sql, calls, durationNanos,
                shareOfEndpointTime, location, null, null, new Problem.Generic(subject, facts));
    }
}
