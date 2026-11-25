package io.github.akulebyakin.qopt.api.session.service;

import java.util.Optional;

import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.user.service.UserDirectory;

import org.springframework.stereotype.Service;

/**
 * The signed-in user (operation {@code getSession}): masked name, own e-mail and current roles of the session's
 * account, read from the database on each call so that the application shows the roles of {@code user_role}.
 */
@Service
public class SessionService {

    private final CurrentUser currentUser;
    private final UserDirectory users;

    public SessionService(CurrentUser currentUser, UserDirectory users) {
        this.currentUser = currentUser;
        this.users = users;
    }

    /** Profile of the signed-in user; empty for a guest (or an account deactivated since sign-in). */
    public Optional<UserDirectory.Profile> currentProfile() {
        return currentUser.id().flatMap(users::activeProfile);
    }
}
