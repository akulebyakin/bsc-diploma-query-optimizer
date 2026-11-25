package io.github.akulebyakin.qopt.api.user.persistence;

import java.time.Instant;
import java.util.List;

/**
 * A user as the administration lists it: {@code displayName} and {@code email} masked ("A. P.", "a***@example.org")
 * except on the viewer's own row; {@code roles} are the codes of {@code user_role} in alphabetical order.
 */
public record UserRow(long id, String displayName, String email, boolean active, Instant lastLoginAt,
        List<String> roles) {

    public UserRow {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
