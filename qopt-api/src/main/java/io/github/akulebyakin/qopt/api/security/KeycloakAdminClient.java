package io.github.akulebyakin.qopt.api.security;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.keycloak.OAuth2Constants;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * Keycloak Admin API of realm {@code qopt} through {@code keycloak-admin-client} (ADR 0019), signed in with the
 * client-credentials grant of {@code qopt-api-admin}, which may only view and manage users. Used for the first
 * administrator and for user administration (SCR-13, {@code UserAdministration}). Users are created with a verified e-mail, because the
 * platform links an account by e-mail only when Keycloak marks it verified, and with a temporary password, so that
 * Keycloak asks for a new one at the first sign-in.
 */
@Component
public class KeycloakAdminClient implements DisposableBean {

    private final Keycloak keycloak;
    private final String realm;

    public KeycloakAdminClient(SecurityProperties properties) {
        SecurityProperties.KeycloakAdmin admin = properties.keycloakAdmin();
        this.realm = admin.realm();
        this.keycloak = admin.configured()
                ? KeycloakBuilder.builder()
                        .serverUrl(admin.serverUrl())
                        .realm(admin.realm())
                        .grantType(OAuth2Constants.CLIENT_CREDENTIALS)
                        .clientId(admin.clientId())
                        .clientSecret(admin.clientSecret())
                        .build()
                : null;
    }

    /** True when the server URL and the client secret are configured. */
    public boolean configured() {
        return keycloak != null;
    }

    /** Id of the Keycloak user with exactly this e-mail. */
    public Optional<UUID> findUserByEmail(String email) {
        List<UserRepresentation> found = users().searchByEmail(email, true);
        return found.stream().findFirst().map(user -> UUID.fromString(user.getId()));
    }

    /**
     * Creates an enabled user whose user name is the e-mail.
     *
     * @return the new user's id (the {@code sub} of its tokens)
     * @throws KeycloakAdminException when Keycloak refuses (e.g. the password policy, or the user exists)
     */
    public UUID createUser(NewIdentityUser user) {
        UserRepresentation representation = new UserRepresentation();
        representation.setUsername(user.email());
        representation.setEmail(user.email());
        representation.setEmailVerified(true);
        representation.setFirstName(user.firstName());
        representation.setLastName(user.lastName());
        representation.setEnabled(true);
        CredentialRepresentation password = new CredentialRepresentation();
        password.setType(CredentialRepresentation.PASSWORD);
        password.setValue(user.temporaryPassword());
        password.setTemporary(true);
        representation.setCredentials(List.of(password));
        try (Response response = users().create(representation)) {
            if (response.getStatus() != Response.Status.CREATED.getStatusCode()) {
                throw new KeycloakAdminException("Keycloak refused to create the user: HTTP " + response.getStatus()
                        + " " + errorMessage(response), response.getStatus());
            }
            return UUID.fromString(CreatedResponseUtil.getCreatedId(response));
        }
    }

    /** Sets the given and family name of a user (own profile, ADR 0055); e-mail and user name stay. */
    public void setName(UUID userId, String firstName, String lastName) {
        call(() -> {
            // the whole representation is sent back, so that the user profile keeps every other attribute
            UserRepresentation representation = users().get(userId.toString()).toRepresentation();
            representation.setFirstName(firstName);
            representation.setLastName(lastName);
            users().get(userId.toString()).update(representation);
        });
    }

    /** Enables or disables a user (deactivation, SCR-13). */
    public void setEnabled(UUID userId, boolean enabled) {
        UserRepresentation representation = new UserRepresentation();
        representation.setEnabled(enabled);
        call(() -> users().get(userId.toString()).update(representation));
    }

    /** Deletes a user (compensation when the platform row cannot be written). */
    public void deleteUser(UUID userId) {
        try (Response response = users().delete(userId.toString())) {
            int status = response.getStatus();
            if (status != Response.Status.NO_CONTENT.getStatusCode()
                    && status != Response.Status.NOT_FOUND.getStatusCode()) {
                throw new KeycloakAdminException("Keycloak refused to delete the user: HTTP " + status, status);
            }
        }
    }

    @Override
    public void destroy() {
        if (keycloak != null) {
            keycloak.close();
        }
    }

    private UsersResource users() {
        if (keycloak == null) {
            throw new KeycloakAdminException("the Keycloak Admin API is not configured "
                    + "(qopt.security.keycloak-admin.server-url and client-secret)");
        }
        return keycloak.realm(realm).users();
    }

    private static void call(Runnable action) {
        try {
            action.run();
        } catch (WebApplicationException e) {
            int status = e.getResponse().getStatus();
            throw new KeycloakAdminException("Keycloak Admin API call failed: HTTP " + status, status);
        }
    }

    /** Keycloak's own message (e.g. the violated password policy); never contains the password. */
    private static String errorMessage(Response response) {
        try {
            return response.hasEntity() ? response.readEntity(String.class) : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    /**
     * A user to create.
     *
     * @param email             e-mail and user name
     * @param firstName         given name
     * @param lastName          family name
     * @param temporaryPassword initial password, to be changed at the first sign-in
     */
    public record NewIdentityUser(String email, String firstName, String lastName, String temporaryPassword) {

        @Override
        public String toString() {
            return "NewIdentityUser[email=***, firstName=" + firstName + ", lastName=" + lastName
                    + ", temporaryPassword=***]";
        }
    }

    /** A refused or failed Admin API call. */
    public static class KeycloakAdminException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        /** HTTP status of Keycloak's answer, or 0 when the call did not reach Keycloak. */
        private final int status;

        public KeycloakAdminException(String message) {
            this(message, 0);
        }

        public KeycloakAdminException(String message, int status) {
            super(message);
            this.status = status;
        }

        /** HTTP status of Keycloak's answer, or 0 when there was none. */
        public int status() {
            return status;
        }

        /** Keycloak answered 409: a user with this user name or e-mail exists. */
        public boolean conflict() {
            return status == Response.Status.CONFLICT.getStatusCode();
        }

        /** Keycloak answered 400: the representation broke a realm rule, e.g. the password policy. */
        public boolean rejectedInput() {
            return status == Response.Status.BAD_REQUEST.getStatusCode();
        }
    }
}
