package io.github.akulebyakin.qopt.platform.security;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.platform.reference.PlatformRole;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Platform users and their roles ({@code user_account}, {@code user_role}; Spring JDBC, ADR 0007). */
@Repository
public class UserAccountRepository {

    /** A user row with its roles. The password hash never leaves the security package. */
    public record UserAccount(long id, String email, String passwordHash, boolean active, List<PlatformRole> roles,
                              String fullName) {

        @Override
        public String toString() {
            return "UserAccount[id=" + id + ", active=" + active + ", roles=" + roles + "]";
        }
    }

    private final JdbcTemplate jdbc;

    public UserAccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Looks a user up by e-mail regardless of letter case (served by the unique index on {@code lower(email)}). */
    public Optional<UserAccount> findByEmail(String email) {
        List<UserAccount> users = jdbc.query("""
                SELECT u.id, u.email, u.full_name, u.password_hash, u.is_active,
                       coalesce(array_agg(r.role_code ORDER BY r.role_code) FILTER (WHERE r.role_code IS NOT NULL),
                                '{}') AS roles
                FROM user_account u
                LEFT JOIN user_role r ON r.user_id = u.id
                WHERE lower(u.email) = lower(?)
                GROUP BY u.id""",
                (rs, n) -> new UserAccount(rs.getLong("id"), rs.getString("email"), rs.getString("password_hash"),
                        rs.getBoolean("is_active"),
                        java.util.Arrays.stream((String[]) rs.getArray("roles").getArray())
                                .map(PlatformRole::valueOf).toList(),
                        rs.getString("full_name")),
                email);
        return users.stream().findFirst();
    }

    public boolean activeAdministratorExists() {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM user_account u JOIN user_role r ON r.user_id = u.id
                               WHERE u.is_active AND r.role_code = 'ADMINISTRATOR')""", Boolean.class));
    }

    /** Creates a user with an already hashed password and the given roles; returns the new id. */
    @Transactional
    public long create(String email, String fullName, String passwordHash, Collection<PlatformRole> roles) {
        Long id = jdbc.queryForObject("""
                INSERT INTO user_account (email, full_name, password_hash) VALUES (?, ?, ?) RETURNING id""",
                Long.class, email, fullName, passwordHash);
        for (PlatformRole role : roles) {
            jdbc.update("INSERT INTO user_role (user_id, role_code) VALUES (?, ?)", id, role.name());
        }
        return id;
    }

    /** Adds a role to an existing user; nothing happens if the user has it already. */
    public void grant(long userId, PlatformRole role) {
        jdbc.update("INSERT INTO user_role (user_id, role_code) VALUES (?, ?) ON CONFLICT DO NOTHING",
                userId, role.name());
    }

    /**
     * Records a successful sign-in. HTTP Basic (API) authenticates every request, so the time is written at most once
     * a minute per user, not on every request.
     */
    public void recordSignIn(long userId) {
        jdbc.update("""
                UPDATE user_account SET last_login_at = now()
                WHERE id = ? AND (last_login_at IS NULL OR last_login_at < now() - interval '1 minute')""", userId);
    }
}
