package io.github.akulebyakin.qopt.api.security;

import java.util.Optional;

import io.github.akulebyakin.qopt.api.config.CurrentUserIdSource;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * The platform user of the current request, from the security context: the browser user of the session or the
 * account of the script client's token. Also feeds {@code qopt.current_user_id} for the audit triggers
 * ({@link CurrentUserIdSource}).
 */
@Component
public class CurrentUser implements CurrentUserIdSource {

    /** {@code user_account.id} of the signed-in caller, or empty for a guest. */
    public Optional<Long> id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return Optional.empty();
        }
        if (authentication instanceof PlatformIdentity identity) {
            return Optional.of(identity.userId());
        }
        if (authentication.getPrincipal() instanceof PlatformIdentity identity) {
            return Optional.of(identity.userId());
        }
        return Optional.empty();
    }

    @Override
    public Optional<Long> currentUserId() {
        return id();
    }
}
