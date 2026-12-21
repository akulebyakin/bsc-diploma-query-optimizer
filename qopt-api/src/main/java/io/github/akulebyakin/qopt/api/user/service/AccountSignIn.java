package io.github.akulebyakin.qopt.api.user.service;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountRepository;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Maps a Keycloak identity to its platform account (ADR 0019), for the browser sign-in and for Bearer tokens:
 * <ol>
 *   <li>the account whose {@code idp_subject} is the token's subject;</li>
 *   <li>otherwise, once, the account with the same e-mail, only when Keycloak marks the e-mail verified and the
 *       account is not linked to another subject yet; the subject is stored, so later sign-ins use step 1;</li>
 *   <li>otherwise, for the experiment script client only, the account configured as its platform user (a service
 *       account has no e-mail). The operator names it, so it is used even when a person's Keycloak user is linked to
 *       it, as every account added with {@code addUser} is (ADR 0037); such a link is kept, an unlinked account is
 *       linked to the service account as in step 2;</li>
 *   <li>otherwise the identity is refused ({@code UNAUTHENTICATED}); a deactivated account is refused with
 *       {@code ACCOUNT_DEACTIVATED} and is neither linked nor marked as signed in.</li>
 * </ol>
 * A browser sign-in may also create the account (self sign-up, ADR 0067): see
 * {@link #signInOrSignUp(IdentityClaims, String, PlatformRole)}.
 * An accepted sign-in updates {@code last_login_at}: always for a browser sign-in, and once per token for Bearer
 * requests (when the last sign-in is older than the token), so that a script does not write a row per request. Log
 * lines carry ids only, never e-mail addresses.
 */
@Service
public class AccountSignIn {

    private static final Logger log = LoggerFactory.getLogger(AccountSignIn.class);

    private final UserAccountRepository accounts;
    private final Clock clock;

    public AccountSignIn(UserAccountRepository accounts, Clock clock) {
        this.accounts = accounts;
        this.clock = clock;
    }

    /**
     * Account of the identity, linked if needed.
     *
     * @param claims        the verified claims
     * @param fallbackEmail e-mail of the account to link when neither subject nor verified e-mail match (the script
     *                      client's configured account), or {@code null}
     * @param issuedAt      issue time of a reused token (Bearer), or {@code null} for an interactive sign-in
     * @throws AccountRefusal when the identity has no active account
     */
    @Transactional
    public SignedInAccount signIn(IdentityClaims claims, String fallbackEmail, Instant issuedAt) {
        UserAccountEntity account = accounts.findByIdpSubject(claims.subject())
                .or(() -> linkable(claims.verifiedEmail(), claims))
                .or(() -> scriptAccount(fallbackEmail))
                .orElseThrow(() -> new AccountRefusal(ErrorCode.UNAUTHENTICATED,
                        "no platform account for subject " + claims.subject()));
        if (!account.isActive()) {
            log.info("Sign-in refused: account {} is deactivated", account.getId());
            throw new AccountRefusal(ErrorCode.ACCOUNT_DEACTIVATED, "account " + account.getId() + " is deactivated");
        }
        if (account.getIdpSubject() == null) {
            account.linkIdentity(claims.subject());
            log.info("Account {} linked to its identity provider subject", account.getId());
        }
        Instant last = account.getLastLoginAt();
        if (issuedAt == null || last == null || last.isBefore(issuedAt)) {
            account.recordSignIn(clock.instant());
        }
        return new SignedInAccount(account.getId(), account.getRoles());
    }

    /**
     * Browser sign-in with self sign-up (ADR 0067): like {@link #signIn(IdentityClaims, String, Instant)}; when no
     * account belongs to the identity and no account has its e-mail, creates an active account with
     * {@code signUpRole}, linked to the subject. The e-mail need not be verified: it is not used to take over an
     * account, and Keycloak refuses duplicate e-mails.
     *
     * @param fullName   name from the ID token, or {@code null}
     * @param signUpRole role of a new account; {@code null} = self sign-up off
     * @throws AccountRefusal when the identity has no active account and none may be created
     */
    @Transactional
    public SignedInAccount signInOrSignUp(IdentityClaims claims, String fullName, PlatformRole signUpRole) {
        try {
            return signIn(claims, null, null);
        } catch (AccountRefusal refusal) {
            String email = claims.email();
            if (signUpRole == null || refusal.code() != ErrorCode.UNAUTHENTICATED || email == null || email.isBlank()
                    || accounts.findByEmailIgnoringCase(email).isPresent()) {
                throw refusal;
            }
            UserAccountEntity account = new UserAccountEntity(email.trim(), nameOf(fullName, email),
                    claims.subject(), EnumSet.of(signUpRole));
            account = accounts.save(account);
            account.recordSignIn(clock.instant());  // last_login_at is not insertable: set on the managed row
            log.info("Account {} created by self sign-up with role {}", account.getId(), signUpRole);
            return new SignedInAccount(account.getId(), account.getRoles());
        }
    }

    /** The token's name, else the e-mail's local part; at most 200 characters (column {@code full_name}). */
    static String nameOf(String fullName, String email) {
        String name = fullName == null || fullName.isBlank() ? email.trim().split("@", 2)[0] : fullName.trim();
        name = name.isBlank() ? email.trim().toLowerCase(Locale.ROOT) : name;
        return name.length() > 200 ? name.substring(0, 200) : name;
    }

    /** The script client's configured account, whatever it is linked to (ADR 0037). */
    private Optional<UserAccountEntity> scriptAccount(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return accounts.findByEmailIgnoringCase(email);
    }

    private Optional<UserAccountEntity> linkable(String email, IdentityClaims claims) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return accounts.findByEmailIgnoringCase(email).filter(account -> {
            if (account.getIdpSubject() == null) {
                return true;
            }
            // the e-mail belongs to an account that another Keycloak user already signed in to
            log.warn("Sign-in refused: account {} is linked to another subject than {}", account.getId(),
                    claims.subject());
            return false;
        });
    }
}
