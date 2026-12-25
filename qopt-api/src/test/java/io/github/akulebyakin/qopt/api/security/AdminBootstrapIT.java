package io.github.akulebyakin.qopt.api.security;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.IdentityProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.UserRepresentation;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * First administrator (ADR 0019) against Keycloak and the database: with no active administrator, the bootstrap
 * creates the Keycloak user with a temporary password (through the client {@code qopt-api-admin}) and the platform
 * account with {@code ADMINISTRATOR}. The test data's administrator is deactivated for the test and restored after.
 */
class AdminBootstrapIT extends AbstractApiIT {

    static final String EMAIL = AdminBootstrapSettings.USERNAME;

    @Autowired
    AdminBootstrap bootstrap;

    private final JdbcTemplate admin = ApiDatabase.adminJdbc();

    @BeforeEach
    void noActiveAdministrator() {
        admin.update("UPDATE user_account SET is_active = false WHERE id IN "
                + "(SELECT user_id FROM user_role WHERE role_code = 'ADMINISTRATOR')");
    }

    @AfterEach
    void restore() {
        admin.update("DELETE FROM user_account WHERE email = ?", EMAIL);
        admin.update("UPDATE user_account SET is_active = true WHERE email = 'olga.admin@example.org'");
        IdentityProvider.realm().users().searchByEmail(EMAIL, true)
                .forEach(user -> IdentityProvider.realm().users().delete(user.getId()).close());
    }

    @Test
    void createsTheKeycloakUserAndThePlatformAdministrator() {
        Optional<Long> created = bootstrap.bootstrap();

        assertThat(created).isPresent();
        List<UserRepresentation> users = IdentityProvider.realm().users().searchByEmail(EMAIL, true);
        assertThat(users).hasSize(1);
        UserRepresentation user = users.getFirst();
        assertThat(user.isEnabled()).isTrue();
        assertThat(user.isEmailVerified()).isTrue();
        assertThat(user.getUsername()).isEqualTo(EMAIL);
        // temporary password: Keycloak asks for a new one at the first sign-in
        assertThat(IdentityProvider.realm().users().get(user.getId()).toRepresentation().getRequiredActions())
                .contains("UPDATE_PASSWORD");
        assertThat(admin.queryForObject("SELECT idp_subject FROM user_account WHERE id = ?", UUID.class,
                created.get())).isEqualTo(UUID.fromString(user.getId()));
        assertThat(admin.queryForList("SELECT role_code FROM user_role WHERE user_id = ?", String.class,
                created.get())).containsExactlyInAnyOrder("ADMINISTRATOR", "DBA", "DEVELOPER", "TECH_LEAD");
        assertThat(admin.queryForObject("SELECT is_active FROM user_account WHERE id = ?", Boolean.class,
                created.get())).isTrue();
        // a second run finds the administrator and does nothing
        assertThat(bootstrap.bootstrap()).isEmpty();
    }

    @Test
    void reusesAnExistingKeycloakUser() {
        UUID subject = IdentityProvider.createUser(EMAIL, true);

        long id = bootstrap.bootstrap().orElseThrow();

        assertThat(admin.queryForObject("SELECT idp_subject FROM user_account WHERE id = ?", UUID.class, id))
                .isEqualTo(subject);
    }

    @Test
    void removesTheNewKeycloakUserWhenThePlatformRowCannotBeWritten() {
        admin.update("INSERT INTO user_account (email, full_name, is_active) VALUES (?, 'Old Admin', false)", EMAIL);

        assertThatThrownBy(bootstrap::bootstrap).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("QOPT_ADMIN_USER");

        assertThat(IdentityProvider.realm().users().searchByEmail(EMAIL, true)).isEmpty();
    }
}
