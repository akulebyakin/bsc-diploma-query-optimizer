package io.github.akulebyakin.qopt.platform.security;

import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.platform.reference.PlatformRole;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Creates the first administrator from {@code QOPT_ADMIN_USER} (an e-mail address) and {@code QOPT_ADMIN_PASSWORD}
 * when no active user with the role {@code ADMINISTRATOR} exists, or, with {@code qopt.admin.create-if-missing}
 * (profile "demo"), when no user with that e-mail exists. An existing user's password is never overwritten; an
 * existing user with that e-mail only receives the role.
 */
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AdminProperties admin;
    private final UserAccountRepository users;
    private final PasswordEncoder encoder;

    public AdminBootstrap(AdminProperties admin, UserAccountRepository users, PasswordEncoder encoder) {
        this.admin = admin;
        this.users = users;
        this.encoder = encoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        Optional<UserAccountRepository.UserAccount> existing = users.findByEmail(admin.user());
        if (users.activeAdministratorExists() && !(admin.createIfMissing() && existing.isEmpty())) {
            return;
        }
        if (existing.isPresent()) {
            users.grant(existing.get().id(), PlatformRole.ADMINISTRATOR);
            log.info("No active administrator found; granted ADMINISTRATOR to the existing user id={}",
                    existing.get().id());
            return;
        }
        long id = users.create(admin.user(), "Administrator", encoder.encode(admin.password()),
                List.of(PlatformRole.ADMINISTRATOR));
        log.info("No active administrator found; created administrator user id={} from QOPT_ADMIN_USER", id);
    }
}
