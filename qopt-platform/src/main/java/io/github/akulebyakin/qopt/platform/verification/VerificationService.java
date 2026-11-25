package io.github.akulebyakin.qopt.platform.verification;

import io.github.akulebyakin.qopt.worker.verification.VerificationAlreadyActiveException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * What the verification pages (SCR-07 to SCR-11, issue #61) need from the platform. The production implementation
 * ({@link JdbcVerificationService}) queues requests and reads stored results; the job that runs queued verifications
 * (PLAN.md Phase 2a step 9) is not part of it. Tests of the pages use an in-memory fake.
 */
public interface VerificationService {

    /** A suggestion with the facts SCR-07 and SCR-09 show about it. */
    record Suggestion(long id, long projectId, long problemId, String problemType, String endpoint, String kind,
                      String status, String summary, String change, boolean changesData) {
    }

    /** A registered database copy ({@code database_snapshot}). */
    record Snapshot(long id, String fileName, long sizeBytes, String serverVersion, Instant registeredAt) {
    }

    /** One measured run (warm-ups included, flagged). */
    record Run(int sequenceNo, String variant, boolean warmup, long durationNanos, int statementCount) {
    }

    /** The stored verdict; ratio and interval are after / before. */
    record Verdict(String code, double ratio, double ciLower, double ciUpper, double baselineCv) {
    }

    /** Before / after numbers of {@code v_verification_summary}. */
    record Metrics(long beforeRuns, long afterRuns, double beforeMedianNanos, double afterMedianNanos,
                   double beforeP95Nanos, double afterP95Nanos, double speedup, double beforeStatements,
                   double afterStatements) {
    }

    /** {@code EXPLAIN (FORMAT JSON)} of one statement, as stored in the evidence. */
    record Plan(String label, String json) {
    }

    /** A verification with everything SCR-08 and SCR-09 show. Lists are empty and records null until it is done. */
    record Verification(long id, Suggestion suggestion, String status, String failureReason, String requestedBy,
                        Instant requestedAt, Instant startedAt, Instant finishedAt, String snapshotFile,
                        int repetitions, int warmupRuns, long orderSeed, long synthesisSeed, String latencyMs,
                        String cpuLimit, int memoryLimitMb, String imageDigest, int queuedAhead, List<Run> runs,
                        Verdict verdict, Metrics metrics, List<Plan> beforePlans, List<Plan> afterPlans) {
    }

    /** One status change of a suggestion; {@code changedBy} is masked ("D. K."). */
    record HistoryEntry(String oldStatus, String newStatus, Instant changedAt, String changedBy, String reason) {
    }

    enum Action { ACCEPT, REJECT, REOPEN }

    /**
     * A tech lead's decision. {@code expectedStatus} is the status the page showed: if it changed in between, nothing
     * is written (ERR-09).
     */
    record Decision(long projectId, long recommendationId, Action action, String expectedStatus, String reason,
                    long userId) {
    }

    /** SCR-10 row. */
    record SuggestionRow(long id, String summary, long problemId, String problemType, String endpoint, String kind,
                         String status, String verdict, Double speedup, Instant lastTested, Long verificationId) {
    }

    /** SCR-11 row; {@code duration} in seconds, null until finished. */
    record VerificationRow(long id, long recommendationId, String summary, String status, String verdict,
                           String requestedBy, Instant requestedAt, Long durationSeconds) {
    }

    Optional<Suggestion> suggestion(long projectId, long recommendationId);

    List<Snapshot> snapshots(long projectId);

    /** Recorded requests of the suggestion's endpoint that ran its query (the workload of SCR-07). */
    long workloadRequests(long projectId, long recommendationId);

    /**
     * Queues a verification and returns its id.
     *
     * @throws VerificationAlreadyActiveException if one is queued or running for the suggestion (ERR-06)
     */
    long start(long projectId, long recommendationId, long snapshotId, int runs, long userId);

    Optional<Verification> verification(long projectId, long verificationId);

    /** Id of the latest verification of a suggestion, if any. */
    Optional<Long> latestVerification(long projectId, long recommendationId);

    List<HistoryEntry> history(long recommendationId);

    /**
     * Applies a decision and returns the new status.
     *
     * @throws DecisionConflictException   if the status is no longer {@code expectedStatus} (ERR-09)
     * @throws DecisionNotAllowedException if the rule forbids it, e.g. accepting without "Improves" (I-08)
     */
    String decide(Decision decision);

    List<SuggestionRow> suggestions(long projectId, String status, String kind, String verdict);

    List<VerificationRow> verifications(long projectId);

    /** ERR-09: someone else changed the status first. */
    class DecisionConflictException extends RuntimeException {
        private final String currentStatus;
        private final String changedBy;
        private final Instant changedAt;

        public DecisionConflictException(String currentStatus, String changedBy, Instant changedAt) {
            super("status is now " + currentStatus);
            this.currentStatus = currentStatus;
            this.changedBy = changedBy;
            this.changedAt = changedAt;
        }

        public String currentStatus() {
            return currentStatus;
        }

        public String changedBy() {
            return changedBy;
        }

        public Instant changedAt() {
            return changedAt;
        }
    }

    /** A decision the rules do not allow (I-08, or a transition the lifecycle of section 3.6 does not have). */
    class DecisionNotAllowedException extends RuntimeException {
        public DecisionNotAllowedException(String message) {
            super(message);
        }
    }
}
