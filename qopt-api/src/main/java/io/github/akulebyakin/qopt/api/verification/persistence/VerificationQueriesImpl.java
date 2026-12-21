package io.github.akulebyakin.qopt.api.verification.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.IndexRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.BatchWriteRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.OrmFixRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RewriteRecommendation;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/** Implementation of {@link VerificationQueries} with the entity manager (Spring Data repository fragment). */
class VerificationQueriesImpl implements VerificationQueries {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Optional<SuggestionFacts> findSuggestion(long recommendationId) {
        List<RecommendationEntity> found = entityManager.createQuery("""
                select r from RecommendationEntity r join fetch r.problem where r.id = :id""",
                RecommendationEntity.class)
                .setParameter("id", recommendationId)
                .getResultList();
        if (found.isEmpty()) {
            return Optional.empty();
        }
        RecommendationEntity r = found.getFirst();
        ProblemFacts problem = problemFacts(r.getProblem().getId());
        List<Long> problemIds = new ArrayList<>(List.of(r.getProblem().getId()));
        entityManager.createQuery("""
                select l.id.problemId from RecommendationProblemEntity l
                where l.id.recommendationId = :id order by l.id.problemId""", Long.class)
                .setParameter("id", recommendationId)
                .getResultList().stream()
                .filter(id -> !problemIds.contains(id))
                .forEach(problemIds::add);
        return Optional.of(new SuggestionFacts(r.getId(), r.getProjectId(), r.getProblem().getId(),
                r.getProblem().getType(), r.getProblem().getEndpointId(), r.getProblem().getFingerprintId(),
                r.getKind(), r.getStatus(), r.getSummary(), r.getBeforeSql(), change(r), problem.endpoint(),
                problem.sql(), problem.scannedTable(), problemIds, r.getMergedIntoId()));
    }

    /**
     * Endpoint name, query and scanned table of a problem in one statement: what {@code ProblemTexts.title} needs, read
     * the way the problem and suggestion features read it ({@code v_problem_list} and the full-scan evidence of the
     * latest detection), so that one problem has one title everywhere.
     */
    private ProblemFacts problemFacts(long problemId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT e.name, f.fingerprint_sql, s.table_name
                  FROM problem p
                  JOIN query_fingerprint f ON f.id = p.fingerprint_id
                  LEFT JOIN endpoint e ON e.id = p.endpoint_id
                  LEFT JOIN LATERAL (SELECT d.analysis_run_id
                                       FROM problem_detection d
                                       JOIN analysis_run a ON a.id = d.analysis_run_id
                                      WHERE d.problem_id = p.id
                                      ORDER BY a.started_at DESC, a.id DESC
                                      LIMIT 1) latest ON true
                  LEFT JOIN full_scan_evidence s
                         ON s.problem_id = p.id AND s.analysis_run_id = latest.analysis_run_id
                 WHERE p.id = :id""")
                .setParameter("id", problemId)
                .getResultList();
        if (rows.isEmpty()) {
            return new ProblemFacts(null, null, null);
        }
        Object[] row = (Object[]) rows.getFirst();
        return new ProblemFacts((String) row[0], (String) row[1], (String) row[2]);
    }

    private record ProblemFacts(String endpoint, String sql, String scannedTable) {
    }

    /** One line that names the change of each recommendation kind. */
    static String change(RecommendationEntity r) {
        return switch (r) {
            case IndexRecommendation index -> index.getIndexDdl();
            case RewriteRecommendation rewrite -> rewrite.getRewrittenSql();
            case OrmFixRecommendation orm -> ormChange(orm);
            case BatchWriteRecommendation batch -> "hibernate.jdbc.batch_size=" + batch.getBatchRows();
            default -> r.getSummary();
        };
    }

    private static String ormChange(OrmFixRecommendation orm) {
        List<OrmChange> changes = orm.getOrmChanges();
        if (changes != null && !changes.isEmpty() && changes.getFirst().snippet() != null
                && !changes.getFirst().snippet().isBlank()) {
            OrmChange first = changes.getFirst();
            return first.target() == null || first.target().isBlank() ? first.snippet()
                    : first.snippet() + " on " + first.target();
        }
        if (orm.getSupportingIndexDdl() != null) {
            return orm.getSupportingIndexDdl();
        }
        return orm.getAfterSqlNote() != null ? orm.getAfterSqlNote() : orm.getSummary();
    }

    @Override
    public WorkloadCounts countWorkload(long projectId, Long endpointId, long fingerprintId) {
        Object[] row = (Object[]) entityManager.createNativeQuery("""
                SELECT count(DISTINCT e.request_id) FILTER (WHERE e.started_at >= now() - interval '1 day'),
                       count(DISTINCT e.request_id) FILTER (WHERE e.started_at >= now() - interval '7 days'),
                       count(DISTINCT e.request_id)
                FROM statement_event e
                JOIN statement_text t ON t.id = e.statement_text_id
                WHERE e.project_id = :projectId AND t.fingerprint_id = :fingerprintId
                  AND e.request_id IS NOT NULL
                  AND e.endpoint_id IS NOT DISTINCT FROM CAST(:endpointId AS bigint)
                  AND e.started_at >= now() - interval '30 days'""")
                .setParameter("projectId", projectId)
                .setParameter("fingerprintId", fingerprintId)
                .setParameter("endpointId", endpointId)
                .getSingleResult();
        return new WorkloadCounts(number(row[0]), number(row[1]), number(row[2]));
    }

    private static long number(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }

    @Override
    public long queue(QueuedRun run) {
        UserAccountEntity user = run.requestedByUserId() == null ? null
                : entityManager.getReference(UserAccountEntity.class, run.requestedByUserId());
        VerificationRunEntity entity = new VerificationRunEntity(
                entityManager.getReference(RecommendationEntity.class, run.recommendationId()),
                entityManager.getReference(SnapshotEntity.class, run.snapshotId()), user, run);
        entityManager.persist(entity);
        entityManager.flush();
        return entity.getId();
    }
}
