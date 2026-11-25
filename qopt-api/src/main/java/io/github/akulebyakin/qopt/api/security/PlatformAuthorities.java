package io.github.akulebyakin.qopt.api.security;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.user.service.IdentityClaims;
import io.github.akulebyakin.qopt.api.user.service.SignedInAccount;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Helpers shared by the browser and Bearer sign-in. */
final class PlatformAuthorities {

    private PlatformAuthorities() {
    }

    /** Authorities of the account's roles in the order of {@link PlatformRole}, plus the extra ones. */
    static List<GrantedAuthority> of(SignedInAccount account, String... extra) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        for (PlatformRole role : PlatformRole.values()) {
            if (account.roles().contains(role)) {
                authorities.add(new SimpleGrantedAuthority(Roles.authority(role)));
            }
        }
        for (String authority : extra) {
            authorities.add(new SimpleGrantedAuthority(authority));
        }
        return List.copyOf(authorities);
    }

    /**
     * Claims of a verified token; {@code null} when the subject is not a UUID (Keycloak user ids are UUIDs, so such a
     * token cannot belong to a platform account).
     */
    static IdentityClaims claims(String subject, String email, Boolean emailVerified) {
        if (subject == null) {
            return null;
        }
        try {
            return new IdentityClaims(UUID.fromString(subject), email, Boolean.TRUE.equals(emailVerified));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
