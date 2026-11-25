package io.github.akulebyakin.qopt.api.verification.persistence;

import java.util.Optional;

/**
 * Reads and writes of the verification feature that need more than a JPQL query method: the polymorphic
 * recommendation, the workload counts on tables without entities, and the insert of a queued job.
 */
public interface VerificationQueries {

    /** The recommendation with its problem and endpoint, in two statements; empty if it does not exist. */
    Optional<SuggestionFacts> findSuggestion(long recommendationId);

    /** Recorded requests per period; one statement on {@code statement_event}. */
    WorkloadCounts countWorkload(long projectId, Long endpointId, long fingerprintId);

    /**
     * Inserts the job as QUEUED and returns its ID. The insert is sent at once, so a second active job of the
     * recommendation fails here with the unique index {@code verification_run_one_active_uq}.
     */
    long queue(QueuedRun run);
}
