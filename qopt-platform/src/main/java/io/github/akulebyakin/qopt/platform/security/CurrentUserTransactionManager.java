package io.github.akulebyakin.qopt.platform.security;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionDefinition;

/**
 * Transaction manager of the platform: at the start of every transaction made for a signed-in user it runs the
 * equivalent of {@code SET LOCAL qopt.current_user_id = '<id>'} (docs/database/design.md section 4). The database
 * triggers for {@code audit_log} and {@code recommendation_status_history} read this setting. {@code SET LOCAL}
 * lasts until the end of the transaction, so a pooled connection never keeps the user of an earlier request.
 * Implemented once here instead of in every service.
 */
public class CurrentUserTransactionManager extends JdbcTransactionManager {

    public static final String CURRENT_USER_SETTING = "qopt.current_user_id";

    public CurrentUserTransactionManager(DataSource dataSource) {
        super(dataSource);
    }

    @Override
    protected void prepareTransactionalConnection(Connection connection, TransactionDefinition definition)
            throws SQLException {
        super.prepareTransactionalConnection(connection, definition);
        Long userId = currentUserId();
        if (userId != null) {
            // set_config(..., true) = SET LOCAL, with a bind parameter instead of string concatenation
            try (PreparedStatement s = connection.prepareStatement("SELECT set_config(?, ?, true)")) {
                s.setString(1, CURRENT_USER_SETTING);
                s.setString(2, Long.toString(userId));
                s.execute();
            }
        }
    }

    /** Id of the signed-in platform user, or null (no user, or a project token on the ingest API). */
    static Long currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof PlatformUser user) {
            return user.id();
        }
        return null;
    }
}
