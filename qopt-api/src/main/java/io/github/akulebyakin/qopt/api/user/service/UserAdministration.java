package io.github.akulebyakin.qopt.api.user.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.KeycloakAdminClient;
import io.github.akulebyakin.qopt.api.security.KeycloakAdminClient.KeycloakAdminException;
import io.github.akulebyakin.qopt.api.security.PlatformSessions;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountRepository;
import io.github.akulebyakin.qopt.api.user.persistence.UserRow;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * User administration (SCR-13, US7.2), ported from {@code qopt-platform}'s {@code UserAdminService} to Keycloak
 * (ADR 0019): the platform keeps the account and its roles, Keycloak keeps the identity and the password.
 * <ul>
 *   <li>The list reads {@code v_user_account_masked}; only the viewer's own row is shown in clear.</li>
 *   <li>{@link #addUser} creates the Keycloak user and then the platform account in one method; if the database insert
 *       fails, the Keycloak user is deleted again (compensation), so no identity without an account is left.</li>
 *   <li>{@link #deactivate} disables the account and its Keycloak user and ends its sessions; the own account cannot
 *       be deactivated (I-09).</li>
 *   <li>{@link #setRoles} replaces the roles and, when they changed, ends the sessions, which keep the authorities of
 *       their sign-in; the own account keeps ADMINISTRATOR (ADR 0038).</li>
 * </ul>
 * Writes run in transactions of {@code CurrentUserJpaTransactionManager}, so the audit rows name the acting
 * administrator. Log lines carry ids only.
 */
@Service
public class UserAdministration {

    /** Field of the request that a password-policy refusal of Keycloak is reported on. */
    static final String PASSWORD_FIELD = "temporaryPassword";

    private static final Logger log = LoggerFactory.getLogger(UserAdministration.class);

    private final UserAccountRepository accounts;
    private final KeycloakAdminClient keycloak;
    private final PlatformSessions sessions;
    private final CurrentUser currentUser;
    private final TransactionTemplate transaction;
    private final TransactionTemplate readTransaction;

    public UserAdministration(UserAccountRepository accounts, KeycloakAdminClient keycloak,
            PlatformSessions sessions, CurrentUser currentUser, PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.keycloak = keycloak;
        this.sessions = sessions;
        this.currentUser = currentUser;
        this.transaction = new TransactionTemplate(transactionManager);
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
    }

    /** One page of users, active first (operation {@code listUsers}); two statements. */
    public UserPage listUsers(int page, int size) {
        long viewer = viewer();
        Page<UserRow> rows = readTransaction.execute(status -> accounts.findPage(viewer, PageRequest.of(page, size)));
        return new UserPage(rows.getContent().stream().map(UserAdministration::toView).toList(), page, size,
                rows.getTotalElements(), rows.getTotalPages());
    }

    /**
     * Adds a user: Keycloak identity with a temporary password and a verified e-mail, then the platform account with
     * its roles, linked by subject (operation {@code addUser}).
     *
     * @throws ApiException {@code EMAIL_TAKEN} when the platform or Keycloak has the e-mail in any letter case
     *                      (ERR-16); {@code VALIDATION_FAILED} on {@value #PASSWORD_FIELD} when Keycloak's password
     *                      policy refuses the password
     */
    public UserView addUser(NewUser user) {
        String email = user.email().strip();
        String fullName = user.fullName().strip();
        Boolean taken = readTransaction.execute(status -> accounts.findByEmailIgnoringCase(email).isPresent());
        if (Boolean.TRUE.equals(taken)) {
            throw emailTaken();
        }
        UUID subject = createIdentity(email, fullName, user.temporaryPassword());
        long viewer = viewer();
        try {
            UserRow row = transaction.execute(status -> {
                long id = accounts.saveAndFlush(new UserAccountEntity(email, fullName, subject, user.roles())).getId();
                return accounts.findRow(id, viewer).orElseThrow();
            });
            log.info("User {} added", row.id());
            return toView(row);
        } catch (DataIntegrityViolationException e) {
            // added at the same moment by someone else (unique lower(email) or idp_subject)
            compensate(subject, e);
            throw emailTaken();
        } catch (RuntimeException e) {
            compensate(subject, e);
            throw e;
        }
    }

    /**
     * Deactivates a user (operation {@code deactivateUser}, C-05): the account and its Keycloak user are disabled in
     * one transaction (a Keycloak failure rolls the account back), then its sessions end. Deactivating an inactive
     * account changes nothing.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown id, {@code OWN_ACCOUNT} for the viewer's own account (I-09)
     */
    public UserView deactivate(long userId) {
        long viewer = viewer();
        if (userId == viewer) {
            requireExists(userId);
            throw new ApiException(ErrorCode.OWN_ACCOUNT, "the own account cannot be deactivated");
        }
        UserRow row = transaction.execute(status -> {
            UserAccountEntity account = accounts.findById(userId).orElseThrow(() -> notFound(userId));
            if (account.isActive()) {
                account.deactivate();
                accounts.flush();
                if (account.getIdpSubject() != null) {
                    keycloak.setEnabled(account.getIdpSubject(), false);
                }
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        endSessions(userId, "deactivated");
                    }
                });
            }
            return accounts.findRow(userId, viewer).orElseThrow();
        });
        return toView(row);
    }

    /**
     * Replaces the roles of a user (operation {@code setUserRoles}, ADR 0038). When the set changed, the user's
     * sessions end after the commit, so that a browser signs in again with the new roles; a bearer token gets them on
     * its next request. The same set again writes nothing.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown id, {@code OWN_ACCOUNT} when the viewer's own account would
     *                      lose ADMINISTRATOR
     */
    public UserView setRoles(long userId, Set<PlatformRole> roles) {
        long viewer = viewer();
        if (userId == viewer && !roles.contains(PlatformRole.ADMINISTRATOR)) {
            requireExists(userId);
            throw new ApiException(ErrorCode.OWN_ACCOUNT, "the own account cannot lose the role ADMINISTRATOR");
        }
        UserRow row = transaction.execute(status -> {
            UserAccountEntity account = accounts.findById(userId).orElseThrow(() -> notFound(userId));
            if (account.replaceRoles(roles)) {
                accounts.flush();
                log.info("Roles of user {} changed", userId);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        endSessions(userId, "roles changed");
                    }
                });
            }
            return accounts.findRow(userId, viewer).orElseThrow();
        });
        return toView(row);
    }

    /**
     * Ends the sessions of an account after a deactivation or a role change, which is committed at this point. If
     * Redis fails, the existing sessions keep their authorities until their timeout (after a deactivation no new
     * sign-in succeeds); the failure is logged as an error for the operator instead of failing the request whose
     * change is already stored.
     */
    void endSessions(long userId, String change) {
        try {
            int ended = sessions.endAll(userId);
            log.info("User {} {}, {} session(s) ended", userId, change, ended);
        } catch (RuntimeException e) {
            log.error("User {} {}, but the sessions could not be ended ({}); they end with their timeout",
                    userId, change, e.getClass().getSimpleName());
        }
    }

    private UUID createIdentity(String email, String fullName, String password) {
        String[] names = splitName(fullName);
        try {
            return keycloak.createUser(new KeycloakAdminClient.NewIdentityUser(email, names[0], names[1], password));
        } catch (KeycloakAdminException e) {
            if (e.conflict()) {
                throw emailTaken();
            }
            if (e.rejectedInput()) {
                // the realm's password policy (length, Latin letter, symbol, not the user name, history); Keycloak's message stays in the log
                log.info("Keycloak refused the new user's password: {}", e.getMessage());
                throw new ApiException(ErrorCode.VALIDATION_FAILED, "the password does not meet the password policy",
                        Map.of(ProblemFactory.FIELD_ERRORS, List.of(
                                new ProblemFactory.FieldErrorItem(PASSWORD_FIELD, FieldErrorCode.FORMAT))));
            }
            throw e;
        }
    }

    /** Deletes the Keycloak user created for a failed insert; a failure is logged and attached to the cause. */
    private void compensate(UUID subject, RuntimeException cause) {
        try {
            keycloak.deleteUser(subject);
            log.warn("User not added: database insert failed ({}), Keycloak user {} deleted again",
                    cause.getClass().getSimpleName(), subject);
        } catch (RuntimeException e) {
            cause.addSuppressed(e);
            log.error("User not added and Keycloak user {} could not be deleted; delete it in Keycloak", subject, e);
        }
    }

    private void requireExists(long userId) {
        Boolean exists = readTransaction.execute(status -> accounts.existsById(userId));
        if (!Boolean.TRUE.equals(exists)) {
            throw notFound(userId);
        }
    }

    private long viewer() {
        return currentUser.id().orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "no platform user"));
    }

    /**
     * Given and family name for Keycloak: the last word is the family name, the words before it the given name; a
     * single word is used for both, so that neither attribute is empty (the realm does not configure its user profile,
     * so Keycloak's default profile applies).
     */
    static String[] splitName(String fullName) {
        String trimmed = fullName.strip();
        int last = trimmed.lastIndexOf(' ');
        if (last < 0) {
            return new String[] {trimmed, trimmed};
        }
        return new String[] {trimmed.substring(0, last).strip(), trimmed.substring(last + 1)};
    }

    static UserView toView(UserRow row) {
        return new UserView(row.id(), row.displayName(), row.email(),
                row.roles().stream().map(PlatformRole::valueOf).sorted().toList(), row.active(), row.lastLoginAt());
    }

    private static ApiException emailTaken() {
        return new ApiException(ErrorCode.EMAIL_TAKEN, "e-mail address already used");
    }

    private static ApiException notFound(long userId) {
        return new ApiException(ErrorCode.NOT_FOUND, "no user " + userId);
    }
}
