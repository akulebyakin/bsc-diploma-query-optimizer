package io.github.akulebyakin.qopt.api.user.service;

import java.util.UUID;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.KeycloakAdminClient;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountRepository;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The profile page (ADR 0056): every signed-in user reads the own account and may change the own full name. The
 * e-mail is the Keycloak user name and the key that links an account (ADR 0019), so it is not changed here.
 * <ul>
 *   <li>The platform database is the source of the name the application shows; the change is written there first,
 *       in a transaction of {@code CurrentUserJpaTransactionManager}, so the audit row names the user.</li>
 *   <li>After the commit the given and family name of the linked Keycloak user are set too, so that Keycloak's own
 *       pages greet the user with the new name. This step is best effort: when Keycloak is not configured, the
 *       account is not linked yet, or the call fails, the platform keeps the new name and the failure is logged.</li>
 * </ul>
 * Log lines carry ids only, never names or e-mail addresses.
 */
@Service
public class OwnProfile {

    private static final Logger log = LoggerFactory.getLogger(OwnProfile.class);

    private final UserAccountRepository accounts;
    private final KeycloakAdminClient keycloak;
    private final CurrentUser currentUser;
    private final TransactionTemplate transaction;
    private final TransactionTemplate readTransaction;

    public OwnProfile(UserAccountRepository accounts, KeycloakAdminClient keycloak, CurrentUser currentUser,
            PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.keycloak = keycloak;
        this.currentUser = currentUser;
        this.transaction = new TransactionTemplate(transactionManager);
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
    }

    /** The own account (operation {@code getProfile}). */
    public ProfileView get() {
        long id = self();
        return readTransaction.execute(status -> toView(account(id)));
    }

    /**
     * Changes the own full name (operation {@code updateProfile}); surrounding spaces are removed and runs of spaces
     * become one. The same name again writes nothing.
     */
    public ProfileView rename(String fullName) {
        long id = self();
        String name = fullName.strip().replaceAll("\\s+", " ");
        Renamed renamed = transaction.execute(status -> {
            UserAccountEntity account = account(id);
            boolean changed = account.rename(name);
            if (changed) {
                accounts.flush();
                log.info("User {} changed the own name", id);
            }
            return new Renamed(toView(account), changed ? account.getIdpSubject() : null);
        });
        if (renamed.subject() != null) {
            renameIdentity(id, renamed.subject(), name);
        }
        return renamed.view();
    }

    private void renameIdentity(long id, UUID subject, String name) {
        if (!keycloak.configured()) {
            return;
        }
        String[] names = UserAdministration.splitName(name);
        try {
            keycloak.setName(subject, names[0], names[1]);
        } catch (RuntimeException e) {
            log.warn("User {} changed the own name, but Keycloak user {} keeps the old one ({})", id, subject,
                    e.getMessage());
        }
    }

    private UserAccountEntity account(long id) {
        return accounts.findWithRoles(id).filter(UserAccountEntity::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "no active account " + id));
    }

    private long self() {
        return currentUser.id().orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "no platform user"));
    }

    private static ProfileView toView(UserAccountEntity account) {
        return new ProfileView(account.getId(), account.getFullName(), account.getEmail(),
                account.getRoles().stream().sorted().toList(), account.getLastLoginAt());
    }

    private record Renamed(ProfileView view, UUID subject) {
    }
}
