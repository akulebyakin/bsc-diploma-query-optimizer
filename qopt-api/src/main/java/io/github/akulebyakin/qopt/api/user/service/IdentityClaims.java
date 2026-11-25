package io.github.akulebyakin.qopt.api.user.service;

import java.util.Objects;
import java.util.UUID;

/**
 * What Keycloak says about an authenticated identity, read from a verified ID token or access token.
 *
 * @param subject       the {@code sub} claim (Keycloak user id)
 * @param email         the {@code email} claim, may be {@code null} (service accounts have none)
 * @param emailVerified the {@code email_verified} claim
 */
public record IdentityClaims(UUID subject, String email, boolean emailVerified) {

    public IdentityClaims {
        Objects.requireNonNull(subject, "subject");
    }

    /** E-mail that may be used to link an account: present and verified by Keycloak. */
    String verifiedEmail() {
        return emailVerified && email != null && !email.isBlank() ? email : null;
    }
}
