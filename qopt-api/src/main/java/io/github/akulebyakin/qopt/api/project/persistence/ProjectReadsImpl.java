package io.github.akulebyakin.qopt.api.project.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.hibernate.query.NativeQuery;

/** Native statements of {@link ProjectReads} (Spring Data repository fragment). */
class ProjectReadsImpl implements ProjectReads {

    /** Figures per project in one statement, as correlated sub-queries (the queries of the former platform). */
    private static final String OVERVIEW = """
            SELECT p.id, p.name, p.created_at,
                   (SELECT count(*) FROM statement_event e
                     WHERE e.project_id = p.id AND e.started_at >= now() - interval '24 hours') AS queries,
                   (SELECT count(*) FROM problem pr WHERE pr.project_id = p.id AND pr.status = 'OPEN') AS open_problems,
                   EXISTS (SELECT 1 FROM database_snapshot s WHERE s.project_id = p.id) AS has_snapshot
              FROM project p
            """;

    private static final String CONNECTION = """
            SELECT p.token_hint, p.token_created_at, s.first_query_at, s.queries,
                   (SELECT count(*) FROM endpoint en WHERE en.project_id = p.id) AS endpoints
              FROM project p
              LEFT JOIN LATERAL (SELECT min(e.started_at) AS first_query_at, count(*) AS queries
                                   FROM statement_event e WHERE e.project_id = p.id) s ON true
             WHERE p.id = :id
            """;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public List<ProjectOverview> overview() {
        return overviewQuery(OVERVIEW + " ORDER BY lower(p.name), p.id").getResultList().stream()
                .map(ProjectReadsImpl::toOverview).toList();
    }

    @Override
    public Optional<ProjectOverview> overview(long projectId) {
        return overviewQuery(OVERVIEW + " WHERE p.id = :id").setParameter("id", projectId).getResultList().stream()
                .map(ProjectReadsImpl::toOverview).findFirst();
    }

    @Override
    public Optional<ConnectionFacts> connection(long projectId) {
        @SuppressWarnings("unchecked")
        NativeQuery<Object[]> query = entityManager.createNativeQuery(CONNECTION).unwrap(NativeQuery.class);
        query.addScalar("token_hint", String.class)
                .addScalar("token_created_at", Instant.class)
                .addScalar("first_query_at", Instant.class)
                .addScalar("queries", Long.class)
                .addScalar("endpoints", Long.class)
                .setParameter("id", projectId);
        return query.getResultList().stream()
                .map(row -> new ConnectionFacts(trimmed((String) row[0]), (Instant) row[1], (Instant) row[2],
                        (Long) row[3], (Long) row[4]))
                .findFirst();
    }

    @Override
    public ProjectEntity newProject(String name, byte[] tokenSha256, String tokenHint, Instant tokenCreatedAt,
            Long createdByUserId) {
        UserAccountEntity createdBy = createdByUserId == null ? null
                : entityManager.getReference(UserAccountEntity.class, createdByUserId);
        ProjectEntity project = new ProjectEntity(name, tokenSha256, tokenHint, tokenCreatedAt, createdBy);
        entityManager.persist(project);
        entityManager.flush();
        return project;
    }

    @SuppressWarnings("unchecked")
    private NativeQuery<Object[]> overviewQuery(String sql) {
        NativeQuery<Object[]> query = entityManager.createNativeQuery(sql).unwrap(NativeQuery.class);
        return query.addScalar("id", Long.class)
                .addScalar("name", String.class)
                .addScalar("created_at", Instant.class)
                .addScalar("queries", Long.class)
                .addScalar("open_problems", Long.class)
                .addScalar("has_snapshot", Boolean.class);
    }

    private static ProjectOverview toOverview(Object[] row) {
        return new ProjectOverview((Long) row[0], (String) row[1], (Instant) row[2], (Long) row[3], (Long) row[4],
                (Boolean) row[5]);
    }

    /** {@code char(4)} is blank-padded by PostgreSQL only for shorter values; strip defensively. */
    private static String trimmed(String value) {
        return value == null ? null : value.strip();
    }
}
