package io.github.akulebyakin.qopt.api.verification.persistence;

import java.time.Instant;
import java.util.Optional;

/**
 * Reads and writes of the verification feature that need more than a JPQL query method: the polymorphic
 * recommendation, the workload counts on tables without entities, and the insert of a queued job.
 */
public interface VerificationQueries {

    /** The recommendation with its problem and endpoint, in two statements; empty if it does not exist. */
    Optional<SuggestionFacts> findSuggestion(long recommendationId);

    /**
     * Recorded executions of the statement per period, in every endpoint and run that sent it: what the worker
     * replays (ADR 0086). Executions that cannot be replayed are not counted (ADR 0098).
     */
    WorkloadCounts countWorkload(long projectId, String sql);

    /**
     * The request or background run that spent the most time in the statement between the two times: mean time in the
     * statement and mean time in the database per run; empty if none was recorded.
     */
    Optional<RunCost> findRunCost(long projectId, String sql, Instant from, Instant to);

    /**
     * Inserts the job as QUEUED and returns its ID. The insert is sent at once, so a second active job of the
     * recommendation fails here with the unique index {@code verification_run_one_active_uq}.
     */
    long queue(QueuedRun run);
}
