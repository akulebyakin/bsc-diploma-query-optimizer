package io.github.akulebyakin.qopt.api.verification.persistence;

import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.IndexRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.OrmChange;
import io.github.akulebyakin.qopt.api.suggestion.persistence.OrmFixRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RewriteRecommendation;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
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
        Long endpointId = r.getProblem().getEndpointId();
        String endpoint = endpointId == null ? null : endpointName(endpointId);
        return Optional.of(new SuggestionFacts(r.getId(), r.getProjectId(), r.getProblem().getId(),
                r.getProblem().getType(), endpointId, r.getProblem().getFingerprintId(), r.getKind(), r.getStatus(),
                r.getSummary(), r.getBeforeSql(), change(r), endpoint));
    }

    private String endpointName(long endpointId) {
        List<?> names = entityManager.createNativeQuery("SELECT name FROM endpoint WHERE id = :id", String.class)
                .setParameter("id", endpointId)
                .getResultList();
        return names.isEmpty() ? null : (String) names.getFirst();
    }

    /** One line that names the change of each recommendation kind. */
    static String change(RecommendationEntity r) {
        return switch (r) {
            case IndexRecommendation index -> index.getIndexDdl();
            case RewriteRecommendation rewrite -> rewrite.getRewrittenSql();
            case OrmFixRecommendation orm -> ormChange(orm);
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
