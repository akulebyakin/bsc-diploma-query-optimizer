package io.github.akulebyakin.qopt.api.user.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

/**
 * The signed-in user's own account (schema {@code Profile}, ADR 0055): name and e-mail in clear, because only the
 * owner of the account sees them.
 */
public record ProfileView(long id, String fullName, String email, List<PlatformRole> roles,
        Instant lastSignInAt) {

    public ProfileView {
        roles = List.copyOf(roles);
    }
}
