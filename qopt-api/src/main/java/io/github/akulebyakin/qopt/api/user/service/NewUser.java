package io.github.akulebyakin.qopt.api.user.service;

import java.util.Set;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

/**
 * A user to add (operation {@code addUser}), validated by the request.
 *
 * @param temporaryPassword initial password, sent to Keycloak only and never stored or logged by the platform
 */
public record NewUser(String email, String fullName, Set<PlatformRole> roles, String temporaryPassword) {

    public NewUser {
        roles = Set.copyOf(roles);
    }

    @Override
    public String toString() {
        return "NewUser[email=***, fullName=***, roles=" + roles + ", temporaryPassword=***]";
    }
}
