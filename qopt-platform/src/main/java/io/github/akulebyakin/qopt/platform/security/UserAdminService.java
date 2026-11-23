package io.github.akulebyakin.qopt.platform.security;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import io.github.akulebyakin.qopt.platform.reference.PlatformRole;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * SCR-13 Users (US7.2, issue #62). Other people's e-mail and name are shown masked through
 * {@code v_user_account_masked}; only the viewer's own row is shown in full. Passwords are stored as hashes of the
 * platform's {@link PasswordEncoder} (bcrypt), never in clear text.
 */
@Service
public class UserAdminService {

    public static final int MIN_PASSWORD_LENGTH = 12;

    /** One row of SCR-13; {@code self} marks the viewer's own account. */
    public record UserRow(long id, String email, String fullName, List<PlatformRole> roles, boolean active,
                          Instant lastSignIn, boolean self) {
    }

    /** The e-mail address is already used (ERR-16). */
    public static class DuplicateEmailException extends RuntimeException {
        public DuplicateEmailException(Throwable cause) {
            super("e-mail address already used", cause);
        }
    }

    /** A user cannot deactivate their own account (I-09). */
    public static class SelfDeactivationException extends RuntimeException {
        public SelfDeactivationException() {
            super("own account");
        }
    }

    private final JdbcTemplate jdbc;
    private final UserAccountRepository users;
    private final PasswordEncoder encoder;

    UserAdminService(JdbcTemplate jdbc, UserAccountRepository users, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.users = users;
        this.encoder = encoder;
    }

    public List<UserRow> list(long viewerId) {
        return jdbc.query("""
                SELECT m.id,
                       CASE WHEN m.id = ? THEN u.email ELSE m.email_masked END AS email,
                       CASE WHEN m.id = ? THEN u.full_name ELSE m.full_name_masked END AS full_name,
                       m.roles, m.is_active, m.last_login_at
                FROM v_user_account_masked m
                LEFT JOIN user_account u ON u.id = m.id AND u.id = ?
                ORDER BY m.is_active DESC, m.id""",
                (rs, n) -> new UserRow(rs.getLong("id"), rs.getString("email"), rs.getString("full_name"),
                        Arrays.stream((String[]) rs.getArray("roles").getArray()).map(PlatformRole::valueOf).toList(),
                        rs.getBoolean("is_active"),
                        rs.getTimestamp("last_login_at") == null ? null : rs.getTimestamp("last_login_at").toInstant(),
                        rs.getLong("id") == viewerId),
                viewerId, viewerId, viewerId);
    }

    /**
     * Creates a user with a temporary password.
     *
     * @throws DuplicateEmailException if the address is used, in any letter case (ERR-16)
     */
    public long create(String email, String fullName, Collection<PlatformRole> roles, String temporaryPassword) {
        try {
            return users.create(email.strip(), fullName.strip(), encoder.encode(temporaryPassword), roles);
        } catch (DuplicateKeyException e) {
            throw new DuplicateEmailException(e);
        }
    }

    /** Replaces the roles of a user. */
    @Transactional
    public void setRoles(long userId, Collection<PlatformRole> roles) {
        jdbc.update("DELETE FROM user_role WHERE user_id = ?", userId);
        for (PlatformRole role : roles) {
            users.grant(userId, role);
        }
    }

    /**
     * Activates or deactivates a user; a deactivated user cannot sign in and keeps their history.
     *
     * @throws SelfDeactivationException if the viewer deactivates their own account (I-09)
     */
    public void setActive(long userId, boolean active, long viewerId) {
        if (!active && userId == viewerId) {
            throw new SelfDeactivationException();
        }
        jdbc.update("UPDATE user_account SET is_active = ?, updated_at = now() WHERE id = ?", active, userId);
    }
}
