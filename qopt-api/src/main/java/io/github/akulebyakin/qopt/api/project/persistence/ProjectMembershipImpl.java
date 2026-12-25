package io.github.akulebyakin.qopt.api.project.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.hibernate.query.NativeQuery;

/** Native statements of {@link ProjectMembership} (Spring Data repository fragment). */
class ProjectMembershipImpl implements ProjectMembership {

    /** Condition on {@code project p} for the user {@code :user}; {@code :every} switches it off. */
    static final String VISIBLE = """
            (:every OR p.created_by_user_id = :user
                OR EXISTS (SELECT 1 FROM project_member m WHERE m.project_id = p.id AND m.user_id = :user))""";

    private static final String MEMBERS = """
            SELECT a.user_id, coalesce(u.full_name, v.full_name_masked) AS display_name,
                   coalesce(u.email, v.email_masked) AS email, a.owner, a.added_at
              FROM (SELECT p.created_by_user_id AS user_id, true AS owner, p.created_at AS added_at
                      FROM project p WHERE p.id = :project AND p.created_by_user_id IS NOT NULL
                    UNION ALL
                    SELECT m.user_id, false, m.added_at
                      FROM project_member m JOIN project p ON p.id = m.project_id
                     WHERE m.project_id = :project AND m.user_id IS DISTINCT FROM p.created_by_user_id) a
              JOIN v_user_account_masked v ON v.id = a.user_id
              LEFT JOIN user_account u ON u.id = a.user_id AND u.id = :viewer
             ORDER BY a.owner DESC, a.added_at, a.user_id
            """;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Optional<Boolean> access(ProjectPart part, long id, long userId, boolean everyProject) {
        String project = switch (part) {
            case PROJECT -> ":id";
            case PROBLEM -> "(SELECT x.project_id FROM problem x WHERE x.id = :id)";
            case SUGGESTION -> "(SELECT x.project_id FROM recommendation x WHERE x.id = :id)";
            case VERIFICATION -> "(SELECT x.project_id FROM verification_run x WHERE x.id = :id)";
        };
        return query("SELECT coalesce(p.created_by_user_id = :user, false) AS owner FROM project p WHERE p.id = "
                + project + " AND " + VISIBLE, Boolean.class)
                .addScalar("owner", Boolean.class)
                .setParameter("id", id).setParameter("user", userId).setParameter("every", everyProject)
                .getResultList().stream().findFirst();
    }

    @Override
    public List<MemberRow> members(long projectId, long viewerId) {
        return query(MEMBERS, Object[].class)
                .addScalar("user_id", Long.class)
                .addScalar("display_name", String.class)
                .addScalar("email", String.class)
                .addScalar("owner", Boolean.class)
                .addScalar("added_at", Instant.class)
                .setParameter("project", projectId).setParameter("viewer", viewerId)
                .getResultList().stream()
                .map(row -> new MemberRow((Long) row[0], (String) row[1], (String) row[2], (Boolean) row[3],
                        (Instant) row[4]))
                .toList();
    }

    @Override
    public Optional<Long> activeAccount(String email) {
        return query("SELECT u.id FROM user_account u WHERE lower(u.email) = lower(:email) AND u.is_active", Long.class)
                .addScalar("id", Long.class).setParameter("email", email).getResultList().stream().findFirst();
    }

    @Override
    public void addMember(long projectId, long userId, Long addedByUserId) {
        query("""
                INSERT INTO project_member (project_id, user_id, added_by_user_id)
                SELECT p.id, :user, :addedBy FROM project p
                 WHERE p.id = :project AND p.created_by_user_id IS DISTINCT FROM :user
                ON CONFLICT DO NOTHING""")
                .setParameter("project", projectId).setParameter("user", userId)
                .setParameter("addedBy", addedByUserId, Long.class).executeUpdate();
    }

    @Override
    public boolean removeMember(long projectId, long userId) {
        return query("DELETE FROM project_member WHERE project_id = :project AND user_id = :user")
                .setParameter("project", projectId).setParameter("user", userId).executeUpdate() > 0;
    }

    @SuppressWarnings("unchecked")
    private <T> NativeQuery<T> query(String sql, Class<T> type) {
        return query(sql);
    }

    @SuppressWarnings("rawtypes")
    private NativeQuery query(String sql) {
        return entityManager.createNativeQuery(sql).unwrap(NativeQuery.class);
    }
}
