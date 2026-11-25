package io.github.akulebyakin.qopt.api.user.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

/** A user of the administration (schema {@code User}); name and e-mail masked except for the viewer's own account. */
public record UserView(long id, String displayName, String email, List<PlatformRole> roles, boolean active,
        Instant lastSignInAt) {

    public UserView {
        roles = List.copyOf(roles);
    }
}
