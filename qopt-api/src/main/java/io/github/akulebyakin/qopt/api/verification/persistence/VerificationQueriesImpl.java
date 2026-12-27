package io.github.akulebyakin.qopt.api.verification.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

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

    private static final Pattern MASKED_ESCAPE = Pattern.compile("\\bescape\\s+\\?", Pattern.CASE_INSENSITIVE);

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
                problem.sql(), problem.scannedTable(), problem.scanFilter(), problem.subject(),
                problemIds, r.getMergedIntoId()));
    }

    /**
     * Endpoint name, query and scanned table of a problem in one statement: what {@code ProblemTexts.title} needs, read
     * the way the problem and suggestion features read it ({@code v_problem_list} and the full-scan evidence of the
     * latest detection), so that one problem has one title everywhere.
     */
    private ProblemFacts problemFacts(long problemId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT e.name, f.fingerprint_sql, s.table_name, s.scan_filter, v.subject
                  FROM problem p
                  JOIN query_fingerprint f ON f.id = p.fingerprint_id
                  LEFT JOIN endpoint e ON e.id = p.endpoint_id
                  LEFT JOIN v_problem_list v ON v.problem_id = p.id
                  LEFT JOIN full_scan_evidence s
                         ON s.problem_id = p.id AND s.analysis_run_id = v.last_run_id
                 WHERE p.id = :id""")
                .setParameter("id", problemId)
                .getResultList();
        if (rows.isEmpty()) {
            return new ProblemFacts(null, null, null, null, null);
        }
        Object[] row = (Object[]) rows.getFirst();
        return new ProblemFacts((String) row[0], (String) row[1], (String) row[2], (String) row[3],
                (String) row[4]);
    }

    private record ProblemFacts(String endpoint, String sql, String scannedTable, String scanFilter, String subject) {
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
    public WorkloadCounts countWorkload(long projectId, String sql) {
        Object[] row = (Object[]) entityManager.createNativeQuery("""
                SELECT count(*) FILTER (WHERE e.started_at >= now() - interval '1 day'),
                       count(*) FILTER (WHERE e.started_at >= now() - interval '7 days'),
                       count(*)
                FROM statement_event e
                JOIN statement_text t ON t.id = e.statement_text_id
                WHERE e.project_id = :projectId AND t.normalized_sql = :sql
                  AND e.started_at >= now() - interval '30 days'
                  AND jsonb_array_length(e.params) >= :placeholders""")
                .setParameter("projectId", projectId)
                .setParameter("sql", sql)
                .setParameter("placeholders", placeholders(sql))
                .getSingleResult();
        return new WorkloadCounts(number(row[0]), number(row[1]), number(row[2]));
    }

    /**
     * Placeholders that need a recorded parameter. A constant that the collector masked has none, and a statement with
     * one cannot be replayed (ADR 0041); only the constant of {@code escape ?} is known.
     */
    static int placeholders(String sql) {
        return (int) (sql.chars().filter(c -> c == '?').count() - MASKED_ESCAPE.matcher(sql).results().count());
    }

    @Override
    public Optional<RunCost> findRunCost(long projectId, String sql, Instant from, Instant to) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT p.name, count(*), avg(s.statement_ns)::float8, avg(r.database_ns)::float8
                FROM (SELECT e.request_id, sum(e.duration_ns) AS statement_ns
                      FROM statement_event e
                      JOIN statement_text t ON t.id = e.statement_text_id
                      WHERE e.project_id = :projectId AND t.normalized_sql = :sql AND e.request_id IS NOT NULL
                        AND e.started_at >= :from AND e.started_at <= :to
                      GROUP BY e.request_id) s
                JOIN request_event r ON r.project_id = :projectId AND r.request_id = s.request_id
                JOIN endpoint p ON p.id = r.endpoint_id
                GROUP BY p.id, p.name
                ORDER BY sum(s.statement_ns) DESC, p.id
                LIMIT 1""")
                .setParameter("projectId", projectId)
                .setParameter("sql", sql)
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
        return rows.stream().findFirst().map(Object[].class::cast)
                .map(r -> new RunCost((String) r[0], number(r[1]), ((Number) r[2]).doubleValue(),
                        ((Number) r[3]).doubleValue()));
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
