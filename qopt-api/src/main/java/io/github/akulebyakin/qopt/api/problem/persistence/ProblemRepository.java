package io.github.akulebyakin.qopt.api.problem.persistence;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Read access to the problems (ADR 0016): the list and detail queries of {@link ProblemSearch} and the facts about the
 * project that the problem list shows. Problems are written only by the worker.
 */
public interface ProblemRepository extends Repository<ProblemListView, Long>, ProblemSearch {

    /** Whether the project exists, whether anything was collected for it, and how its latest analysis went. */
    @Query(nativeQuery = true, value = """
            SELECT EXISTS (SELECT 1 FROM project WHERE id = :projectId) AS "projectExists",
                   EXISTS (SELECT 1 FROM statement_event WHERE project_id = :projectId) AS "hasQueries",
                   (SELECT r.full_scan_status FROM analysis_run r WHERE r.project_id = :projectId
                     ORDER BY r.started_at DESC, r.id DESC LIMIT 1) AS "fullScanStatus"
            """)
    ProjectFacts projectFacts(@Param("projectId") long projectId);
}
