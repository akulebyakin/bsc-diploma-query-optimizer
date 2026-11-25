package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.ingest.batch.TestBatches;
import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRun;
import io.github.akulebyakin.qopt.worker.analysis.Fingerprints;
import io.github.akulebyakin.qopt.worker.analysis.NPlusOneAdvisor;
import io.github.akulebyakin.qopt.worker.analysis.Problem;
import io.github.akulebyakin.qopt.worker.analysis.Recommendation;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Storage of analysis results in the V8 tables: an N+1 fix whose parent table could not be resolved (no catalog
 * foreign key, no parent statement) is stored with {@code parent_table = NULL} and read back unchanged. Needs Docker.
 */
class AnalysisStorageIT extends AbstractPostgresIT {

    @Autowired
    AnalysisRepository repository;

    @Test
    void nPlusOneFixWithoutParentTableIsStoredAndReadBack() throws Exception {
        String token = registerProject("petclinic");
        ingest(token, TestBatches.twoStatements());
        long projectId = jdbc.queryForObject("SELECT id FROM project", Long.class);
        String sql = TestBatches.VISITS_SQL;
        Problem problem = new Problem(null, Problem.N_PLUS_ONE, Problem.OPEN, null, Fingerprints.of(sql), sql, 12,
                960_000, 1.0, StatementRow.Location.UNKNOWN, new Problem.NPlusOne(null, 12, 12, 1), null);
        Recommendation fix = new Recommendation(null, null, Recommendation.N_PLUS_ONE_FIX, Recommendation.UNVERIFIED,
                "N+1 on ? -> visits.pet_id", null, sql, null, "no IN after-variant: test", null, "visits", "pet_id",
                null, "? -> visits.pet_id", 16, List.of(new NPlusOneAdvisor.OrmChange("BATCH_SIZE", "@BatchSize")));
        AnalysisRun run = new AnalysisRun(null, projectId, Instant.now(), Instant.now(), 2, 1, 10, 10_000, "SKIPPED",
                "no analysis database", 0, 0, 0, 0, 0);

        repository.saveRun(run, List.of(new AnalysisRepository.ProblemDraft(problem, List.of(fix))));

        assertThat(jdbc.queryForObject("SELECT parent_table FROM orm_fix_recommendation", String.class)).isNull();
        Recommendation stored = repository.recommendations(projectId, null, null, null).get(0);
        assertThat(stored.parentTable()).isNull();
        assertThat(stored.parentSql()).isNull();
        assertThat(stored.childTable()).isEqualTo("visits");
        assertThat(stored.association()).isEqualTo("? -> visits.pet_id");
        assertThat(stored.ormChanges()).containsExactlyElementsOf(fix.ormChanges());
        Problem storedProblem = repository.problems(projectId, null, null, null).get(0);
        assertThat(storedProblem.nPlusOne()).isEqualTo(problem.nPlusOne());
        assertThat(storedProblem.endpoint()).isNull();
    }
}
