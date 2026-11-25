package io.github.akulebyakin.qopt.api.config;

import java.util.Optional;

/**
 * Platform user ({@code user_account.id}) on whose behalf the current transaction runs, for the audit and status
 * history triggers (docs/database/design.md section 4). Step B7 provides the implementation that reads the signed-in
 * user; until then no request has a user.
 */
@FunctionalInterface
public interface CurrentUserIdSource {

    /** ID of the acting user, or empty (no signed-in user). */
    Optional<Long> currentUserId();
}
