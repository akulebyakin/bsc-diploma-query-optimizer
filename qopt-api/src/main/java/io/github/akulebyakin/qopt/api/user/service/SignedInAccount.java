package io.github.akulebyakin.qopt.api.user.service;

import java.util.Set;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

/** Platform account of an accepted sign-in: its id and its roles from {@code user_role}. */
public record SignedInAccount(long id, Set<PlatformRole> roles) {

    public SignedInAccount {
        roles = Set.copyOf(roles);
    }
}
