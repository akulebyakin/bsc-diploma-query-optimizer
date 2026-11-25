package io.github.akulebyakin.qopt.api.analysis.persistence;

import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Read access to {@code analysis_run} for the experiment scripts; the worker writes the table. */
public interface AnalysisRunRepository extends Repository<AnalysisRunEntity, Long> {

    /** Runs of the project, newest first, with their detection counts; one statement. */
    @Query("""
            select new io.github.akulebyakin.qopt.api.analysis.persistence.AnalysisRunRow(
                a.id, a.projectId, a.snapshotId, a.startedAt, a.finishedAt, a.statements, a.requests,
                a.fullScanStatus,
                (select count(d) from ProblemDetectionEntity d where d.id.analysisRunId = a.id))
            from AnalysisRunEntity a
            where a.projectId = :projectId
            order by a.startedAt desc, a.id desc""")
    List<AnalysisRunRow> findNewest(@Param("projectId") long projectId, Limit limit);

    /** True when the project exists. */
    @Query("select count(p) > 0 from ProjectEntity p where p.id = :projectId")
    boolean projectExists(@Param("projectId") long projectId);
}
