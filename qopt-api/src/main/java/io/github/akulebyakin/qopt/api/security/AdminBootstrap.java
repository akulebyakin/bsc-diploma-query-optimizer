package io.github.akulebyakin.qopt.api.security;

import java.util.Optional;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.user.service.AdministratorAccounts;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * First administrator (ADR 0019): at start-up, when no active platform account has the role {@code ADMINISTRATOR} and
 * {@code QOPT_ADMIN_USER} (an e-mail) and {@code QOPT_ADMIN_PASSWORD} are set, creates the Keycloak user with that
 * temporary password (or reuses an existing Keycloak user with that e-mail, keeping its password) and the platform
 * account with {@code ADMINISTRATOR}, linked by subject. If the platform row cannot be written, a Keycloak user created
 * here is deleted again. A failure stops the start-up, so that a misconfiguration is noticed at once.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    static final String FIRST_NAME = "Platform";
    static final String LAST_NAME = "Administrator";

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AdministratorAccounts administrators;
    private final KeycloakAdminClient keycloak;
    private final SecurityProperties.Bootstrap settings;

    public AdminBootstrap(AdministratorAccounts administrators, KeycloakAdminClient keycloak,
            SecurityProperties properties) {
        this.administrators = administrators;
        this.keycloak = keycloak;
        this.settings = properties.bootstrap();
    }

    @Override
    public void run(ApplicationArguments args) {
        bootstrap();
    }

    /**
     * Creates the first administrator if needed.
     *
     * @return the id of the new platform account, or empty when nothing was done
     */
    public Optional<Long> bootstrap() {
        if (administrators.activeAdministratorExists()) {
            return Optional.empty();
        }
        if (!settings.requested()) {
            log.warn("No active administrator exists; set QOPT_ADMIN_USER and QOPT_ADMIN_PASSWORD to create one");
            return Optional.empty();
        }
        String email = settings.username();
        Optional<UUID> existing = keycloak.findUserByEmail(email);
        UUID subject = existing.orElseGet(() -> keycloak.createUser(new KeycloakAdminClient.NewIdentityUser(email,
                FIRST_NAME, LAST_NAME, settings.password())));
        try {
            long id = administrators.createAdministrator(email, FIRST_NAME + " " + LAST_NAME, subject);
            log.info("First administrator created: account {} ({} Keycloak user)", id,
                    existing.isPresent() ? "existing" : "new");
            return Optional.of(id);
        } catch (RuntimeException e) {
            if (existing.isEmpty()) {
                keycloak.deleteUser(subject);
            }
            throw e;
        }
    }
}
