package io.github.akulebyakin.qopt.api.verification.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Verification jobs as the API reads and changes them (step B10). The API role may insert a job and change only its
 * status (migration V14), so a cancellation is one {@code UPDATE ... SET status} statement and never a dirty-checked
 * entity update. Every read is one statement, also for lists (no lazy loading after the query).
 */
public interface VerificationRunRepository extends Repository<VerificationRunEntity, Long>, VerificationQueries {

    String ROW = """
            select new io.github.akulebyakin.qopt.api.verification.persistence.VerificationRow(
                v.id, v.projectId, r.id, r.summary, r.problem.id, v.status, v.requestedAt, v.startedAt,
                v.finishedAt, u.fullNameMasked, v.requestedBy.id, v.repetitions, v.failureReason, d.verdict,
                (select count(q) from VerificationRunEntity q
                 where q.status = :queued
                   and (q.requestedAt < v.requestedAt or (q.requestedAt = v.requestedAt and q.id < v.id))),
                v.progressStep, v.progressRun)
            from VerificationRunEntity v
            join v.recommendation r
            left join UserAccountMaskedView u on u.id = v.requestedBy.id
            left join VerificationVerdictEntity d on d.verificationRunId = v.id
            """;

    /** The verification with title, masked requester, verdict and queue position. */
    @Query(ROW + "where v.id = :id")
    Optional<VerificationRow> findRow(@Param("id") long id, @Param("queued") VerificationStatus queued);

    /** Verifications of the project, newest first, ID as tie breaker; page query plus count query. */
    @Query(value = """
            select new io.github.akulebyakin.qopt.api.verification.persistence.VerificationListRow(
                v.id, r.id, r.summary, v.status, d.verdict, u.fullNameMasked, v.requestedAt, v.startedAt,
                v.finishedAt, sv.beforeMedianNs, sv.afterMedianNs, sv.speedup)
            from VerificationRunEntity v
            join v.recommendation r
            left join UserAccountMaskedView u on u.id = v.requestedBy.id
            left join VerificationVerdictEntity d on d.verificationRunId = v.id
            left join VerificationSummaryView sv on sv.verificationRunId = v.id
            where v.projectId = :projectId
            order by v.requestedAt desc, v.id desc""",
            countQuery = "select count(v) from VerificationRunEntity v where v.projectId = :projectId")
    Page<VerificationListRow> findPage(@Param("projectId") long projectId, Pageable pageable);

    /** Verdict, statistics and conditions; empty while the verification has no verdict. */
    @Query("""
            select new io.github.akulebyakin.qopt.api.verification.persistence.ResultFacts(
                s.fileName, v.warmupRuns, v.cpuLimit, v.memoryLimitMb, v.latencyMs, v.orderSeed, v.synthesisSeed,
                v.imageDigest, d.verdict, d.ratio, d.ciLower, d.ciUpper, d.baselineCv, sv.beforeMedianNs,
                sv.beforeP95Ns, sv.beforeAvgStatements, sv.afterMedianNs, sv.afterP95Ns, sv.afterAvgStatements,
                v.evidence, v.scenarioVersionId, sv.requestsPerRun,
                v.workloadPeriod)
            from VerificationRunEntity v
            join v.snapshot s
            join VerificationVerdictEntity d on d.verificationRunId = v.id
            join VerificationSummaryView sv on sv.verificationRunId = v.id
            where v.id = :id""")
    Optional<ResultFacts> findResultFacts(@Param("id") long id);

    /** Measured runs (warm-ups excluded) in the interleaved order. */
    @Query("""
            select m from VerificationMeasurementEntity m
            where m.verificationRunId = :id and m.warmup = false
            order by m.sequenceNo""")
    List<VerificationMeasurementEntity> findMeasuredRuns(@Param("id") long id);

    /** The recommendation a job verifies; empty for an unknown job. */
    @Query("select v.recommendation.id from VerificationRunEntity v where v.id = :id")
    Optional<Long> findRecommendationId(@Param("id") long id);

    /** The queued or running job of the recommendation (at most one, unique index). */
    @Query("select v.id from VerificationRunEntity v where v.recommendation.id = :recommendationId "
            + "and v.status in :active")
    Optional<Long> findActiveId(@Param("recommendationId") long recommendationId,
            @Param("active") Collection<VerificationStatus> active);

    /** The newest job of the recommendation. */
    @Query("""
            select new io.github.akulebyakin.qopt.api.verification.persistence.LatestRun(v.id, v.status)
            from VerificationRunEntity v where v.recommendation.id = :recommendationId
            order by v.requestedAt desc, v.id desc""")
    List<LatestRun> findLatestRun(@Param("recommendationId") long recommendationId, Limit limit);

    /** The newest finished job of the recommendation with its verdict and speed-up. */
    @Query("""
            select new io.github.akulebyakin.qopt.api.verification.persistence.LatestDone(
                s.verificationRunId, s.verdict, s.speedup, s.finishedAt)
            from VerificationSummaryView s
            where s.recommendationId = :recommendationId and s.status = :done
            order by s.finishedAt desc, s.verificationRunId desc""")
    List<LatestDone> findLatestDone(@Param("recommendationId") long recommendationId,
            @Param("done") VerificationStatus done, Limit limit);

    /** Status history of the recommendation, oldest first, with masked names. */
    @Query("""
            select new io.github.akulebyakin.qopt.api.verification.persistence.HistoryRow(
                h.oldStatus, h.newStatus, h.changedAt, u.fullNameMasked, h.reason)
            from StatusHistoryEntity h
            left join UserAccountMaskedView u on u.id = h.changedBy.id
            where h.recommendation.id = :recommendationId
            order by h.changedAt, h.id""")
    List<HistoryRow> findHistory(@Param("recommendationId") long recommendationId);

    /** Usable database copies of the project, newest first, with the masked name of who registered them. */
    @Query("""
            select new io.github.akulebyakin.qopt.api.verification.persistence.SnapshotRow(
                s.id, s.fileName, s.serverVersion, s.sizeBytes, s.registeredAt, u.fullNameMasked,
                case when s.storedName is not null then true else false end)
            from SnapshotEntity s
            left join UserAccountMaskedView u on u.id = s.registeredBy.id
            where s.project.id = :projectId and s.fileDeletedAt is null
            order by s.registeredAt desc, s.id desc""")
    List<SnapshotRow> findSnapshots(@Param("projectId") long projectId);

    /**
     * Sets the status from {@code from} to {@code to} when the job still has {@code from}; returns the number of
     * changed rows (0 or 1). Compare-and-set, so a job the worker claimed in between is not changed.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update VerificationRunEntity v set v.status = :to where v.id = :id and v.status = :from")
    int changeStatus(@Param("id") long id, @Param("from") VerificationStatus from,
            @Param("to") VerificationStatus to);
}
