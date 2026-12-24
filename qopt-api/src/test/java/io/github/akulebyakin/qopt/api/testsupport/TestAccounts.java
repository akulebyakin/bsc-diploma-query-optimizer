package io.github.akulebyakin.qopt.api.testsupport;

import java.util.List;
import java.util.UUID;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Platform accounts for the integration tests, inserted as {@code app_admin} outside the code under test. Every
 * account has a unique e-mail, so tests sharing the database do not see each other's rows. The ids are real, because
 * the acting user's id ends up in foreign keys ({@code created_by_user_id}, {@code audit_log.actor_user_id}).
 */
public final class TestAccounts {

    private TestAccounts() {
    }

    /** A new active account with the given roles; returns its id. */
    public static long create(String fullName, PlatformRole... roles) {
        return create("user-" + UUID.randomUUID() + "@example.org", fullName, roles);
    }

    /** A new active account with this e-mail and the given roles; returns its id. */
    public static long create(String email, String fullName, PlatformRole... roles) {
        JdbcTemplate admin = ApiDatabase.adminJdbc();
        Long id = admin.queryForObject("INSERT INTO user_account (email, full_name) VALUES (?, ?) RETURNING id",
                Long.class, email, fullName);
        for (PlatformRole role : roles) {
            admin.update("INSERT INTO user_role (user_id, role_code) VALUES (?, ?)", id, role.name());
        }
        return id;
    }

    /** A new active account that is a member of no project, like a person who has just signed up. */
    public static long outsider(String fullName, PlatformRole... roles) {
        return create(ApiDatabase.OUTSIDER + UUID.randomUUID() + "@example.org", fullName, roles);
    }

    /** Actor ids of the audit rows of one table row, oldest first. */
    public static List<Long> auditActors(String table, Object primaryKey) {
        return ApiDatabase.adminJdbc().queryForList(
                "SELECT actor_user_id FROM audit_log WHERE table_name = ? AND row_pk = ? ORDER BY id", Long.class,
                table, String.valueOf(primaryKey));
    }
}
