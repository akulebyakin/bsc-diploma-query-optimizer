package io.github.akulebyakin.qopt.api.user.service;

import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.user.persistence.UserAccountRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read access to accounts for other features (the signed-in user's profile). */
@Service
public class UserDirectory {

    private final UserAccountRepository accounts;

    public UserDirectory(UserAccountRepository accounts) {
        this.accounts = accounts;
    }

    /** Masked name, own e-mail and roles of an active account, in one query; empty for unknown or inactive ids. */
    @Transactional(readOnly = true)
    public Optional<Profile> activeProfile(long id) {
        return accounts.findProfile(id)
                .filter(profile -> profile.active())
                .map(profile -> new Profile(profile.id(), profile.displayName(), profile.email(), profile.roles()));
    }

    /** Profile of the signed-in user ({@code CurrentUser} of the contract). */
    public record Profile(long id, String displayName, String email, List<String> roles) {

        public Profile {
            roles = List.copyOf(roles);
        }
    }
}
