package io.github.akulebyakin.qopt.api.security;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

/** Bean {@code accessRules} evaluated by {@link Allowed}: applies the matrix {@link Action}. */
@Component("accessRules")
public class AccessRules {

    /** True when the signed-in caller may perform the named action. */
    public boolean allows(Authentication authentication, String action) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return false;
        }
        return Action.valueOf(action).allows(authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).toList());
    }
}
