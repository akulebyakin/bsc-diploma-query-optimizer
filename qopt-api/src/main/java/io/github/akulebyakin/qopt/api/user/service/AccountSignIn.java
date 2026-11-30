package io.github.akulebyakin.qopt.api.user.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountRepository;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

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
