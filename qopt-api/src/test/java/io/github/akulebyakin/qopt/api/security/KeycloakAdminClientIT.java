package io.github.akulebyakin.qopt.api.security;

import java.util.UUID;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.IdentityProvider;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.UserRepresentation;

import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@link KeycloakAdminClient} against the realm, signed in as {@code qopt-api-admin} (manage-users, view-users). */
class KeycloakAdminClientIT extends AbstractApiIT {

    @Autowired
    KeycloakAdminClient client;

    @Test
    void createsFindsDisablesAndDeletesAUser() {
        String email = "admin-client@example.org";

        UUID id = client.createUser(new KeycloakAdminClient.NewIdentityUser(email, "Ada", "Client",
                "Temporary-" + UUID.randomUUID()));

        assertThat(client.configured()).isTrue();
        assertThat(client.findUserByEmail(email)).contains(id);
        client.setEnabled(id, false);
        UserRepresentation stored = IdentityProvider.realm().users().get(id.toString()).toRepresentation();
        assertThat(stored.isEnabled()).isFalse();
        assertThat(stored.getFirstName()).isEqualTo("Ada");
        client.deleteUser(id);
        assertThat(client.findUserByEmail(email)).isEmpty();
        // deleting again is not an error
        client.deleteUser(id);
    }

    @Test
    void thePasswordPolicyIsEnforcedByKeycloak() {
        assertThatThrownBy(() -> client.createUser(new KeycloakAdminClient.NewIdentityUser("short@example.org",
                "Sho", "Rt", "short")))
                .isInstanceOf(KeycloakAdminClient.KeycloakAdminException.class)
                .hasMessageContaining("HTTP 400")
                .hasMessageNotContaining("\"short\"");
        assertThat(client.findUserByEmail("short@example.org")).isEmpty();
    }

    @Test
    void aDuplicateUserIsRefused() {
        IdentityProvider.createUser("twice@example.org", true);

        assertThatThrownBy(() -> client.createUser(new KeycloakAdminClient.NewIdentityUser("twice@example.org",
                "Two", "Ce", "Temporary-" + UUID.randomUUID())))
                .isInstanceOf(KeycloakAdminClient.KeycloakAdminException.class)
                .hasMessageContaining("HTTP 409");
    }

    @Test
    void disablingAnUnknownUserFails() {
        assertThatThrownBy(() -> client.setEnabled(UUID.randomUUID(), false))
                .isInstanceOf(KeycloakAdminClient.KeycloakAdminException.class)
                .hasMessageContaining("HTTP 404");
    }
}
