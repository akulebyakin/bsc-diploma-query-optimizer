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

    /**
     * Contact times of the collector (ADR 0060). Batches stored before V26 or loaded as test data have no contact row,
     * so their times come from {@code ingest_batch}.
     */
    private static final String CONTACT = """
                   coalesce(c.last_seen_at, (SELECT max(b.received_at) FROM ingest_batch b
                                              WHERE b.project_id = p.id)) AS last_seen_at,
                   coalesce(c.last_data_at, (SELECT max(b.received_at) FROM ingest_batch b
                                              WHERE b.project_id = p.id AND b.statement_count > 0)) AS last_data_at,
                   c.last_rejected_at
            """;

    /** Figures per project in one statement, as correlated sub-queries (the queries of the former platform). */
    private static final String OVERVIEW = """
            SELECT p.id, p.name, p.created_at,
                   (SELECT count(*) FROM statement_event e
                     WHERE e.project_id = p.id AND e.started_at >= now() - interval '24 hours') AS queries,
                   (SELECT count(*) FROM problem pr WHERE pr.project_id = p.id AND pr.status = 'OPEN') AS open_problems,
                   EXISTS (SELECT 1 FROM database_snapshot s
                            WHERE s.project_id = p.id AND s.file_deleted_at IS NULL) AS has_snapshot,
                   coalesce(p.created_by_user_id = :user, false) AS owned,
            """ + CONTACT + """
              FROM project p
              LEFT JOIN collector_contact c ON c.project_id = p.id
            """;

    private static final String CONNECTION = """
            SELECT p.token_hint, p.token_created_at, s.first_query_at, s.queries,
                   (SELECT count(*) FROM endpoint en WHERE en.project_id = p.id) AS endpoints,
                   coalesce(c.rejected_count, 0) AS rejected_count, c.previous_token_hint,
            """ + CONTACT + """
              FROM project p
              LEFT JOIN collector_contact c ON c.project_id = p.id
              LEFT JOIN LATERAL (SELECT min(e.started_at) AS first_query_at, count(*) AS queries
                                   FROM statement_event e WHERE e.project_id = p.id) s ON true
             WHERE p.id = :id
            """;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public List<ProjectOverview> overview(long userId, boolean everyProject) {
        return overviewQuery(OVERVIEW + " WHERE " + ProjectMembershipImpl.VISIBLE + " ORDER BY lower(p.name), p.id")
                .setParameter("user", userId).setParameter("every", everyProject).getResultList().stream()
                .map(ProjectReadsImpl::toOverview).toList();
    }

    @Override
    public Optional<ProjectOverview> overviewOf(long projectId, long userId) {
        return overviewQuery(OVERVIEW + " WHERE p.id = :id")
                .setParameter("id", projectId).setParameter("user", userId).getResultList().stream()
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
                .addScalar("rejected_count", Integer.class)
                .addScalar("previous_token_hint", String.class)
                .addScalar("last_seen_at", Instant.class)
                .addScalar("last_data_at", Instant.class)
                .addScalar("last_rejected_at", Instant.class)
                .setParameter("id", projectId);
        return query.getResultList().stream()
                .map(row -> new ConnectionFacts(trimmed((String) row[0]), (Instant) row[1], (Instant) row[2],
                        (Long) row[3], (Long) row[4], (Instant) row[7], (Instant) row[8], (Instant) row[9],
                        (Integer) row[5], trimmed((String) row[6])))
                .findFirst();
    }

    @Override
    public void rememberReplacedKey(long projectId, byte[] tokenSha256, String tokenHint) {
        entityManager.createNativeQuery("""
                INSERT INTO collector_contact (project_id, previous_token_sha256, previous_token_hint)
                VALUES (:id, :digest, :hint)
                ON CONFLICT (project_id) DO UPDATE
                   SET previous_token_sha256 = excluded.previous_token_sha256,
                       previous_token_hint = excluded.previous_token_hint,
                       last_rejected_at = NULL, rejected_count = 0""")
                .setParameter("id", projectId)
                .setParameter("digest", tokenSha256)
                .setParameter("hint", tokenHint)
                .executeUpdate();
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
                .addScalar("has_snapshot", Boolean.class)
                .addScalar("last_seen_at", Instant.class)
                .addScalar("last_data_at", Instant.class)
                .addScalar("last_rejected_at", Instant.class)
                .addScalar("owned", Boolean.class);
    }

    private static ProjectOverview toOverview(Object[] row) {
        return new ProjectOverview((Long) row[0], (String) row[1], (Instant) row[2], (Long) row[3], (Long) row[4],
                (Boolean) row[5], (Instant) row[6], (Instant) row[7], (Instant) row[8], (Boolean) row[9]);
    }

    /** {@code char(4)} is blank-padded by PostgreSQL only for shorter values; strip defensively. */
    private static String trimmed(String value) {
        return value == null ? null : value.strip();
    }
}
