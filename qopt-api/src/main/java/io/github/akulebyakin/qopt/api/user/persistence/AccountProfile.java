package io.github.akulebyakin.qopt.api.user.persistence;

import java.util.List;

/**
 * Projection for the signed-in user: masked name and role codes from {@code v_user_account_masked}, the own e-mail
 * from {@code user_account}.
 */
public record AccountProfile(long id, String displayName, String email, boolean active, List<String> roles) {

    public AccountProfile {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
