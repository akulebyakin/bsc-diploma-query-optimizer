package io.github.akulebyakin.qopt.api.user.service;

import java.util.EnumSet;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountRepository;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Platform side of the first administrator (ADR 0019, {@code AdminBootstrap}). */
@Service
public class AdministratorAccounts {

    private final UserAccountRepository accounts;

    public AdministratorAccounts(UserAccountRepository accounts) {
        this.accounts = accounts;
    }

    /** True when an active account has the role {@code ADMINISTRATOR}. */
    @Transactional(readOnly = true)
    public boolean activeAdministratorExists() {
        return accounts.existsActiveWithRole(PlatformRole.ADMINISTRATOR);
    }

    /**
     * Inserts an active account with every role, linked to the Keycloak user. The first user is usually alone and has to
     * reach a tested suggestion without another person (ADR 0074); the roles can be taken away in SCR-13 later.
     *
     * @return the id of the new account
     * @throws IllegalStateException when an account with this e-mail exists already (left for the operator)
     */
    @Transactional
    public long createAdministrator(String email, String fullName, UUID subject) {
        if (accounts.findByEmailIgnoringCase(email).isPresent()) {
            throw new IllegalStateException("an account with the administrator's e-mail exists but is not an active "
                    + "administrator; activate it or choose another QOPT_ADMIN_USER");
        }
        return accounts.save(new UserAccountEntity(email, fullName, subject, EnumSet.allOf(PlatformRole.class)))
                .getId();
    }
}
