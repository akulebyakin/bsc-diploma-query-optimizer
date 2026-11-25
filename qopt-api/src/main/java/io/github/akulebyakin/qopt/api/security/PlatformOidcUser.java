package io.github.akulebyakin.qopt.api.security;

import java.util.Collection;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;

/**
 * Browser principal: the Keycloak OIDC user (ID token kept for RP-initiated logout) with the platform account id and
 * the authorities of its roles. Stored in the HTTP session (Redis), hence serializable.
 */
public class PlatformOidcUser extends DefaultOidcUser implements PlatformIdentity {

    private static final long serialVersionUID = 1L;

    private final long userId;

    public PlatformOidcUser(long userId, Collection<? extends GrantedAuthority> authorities, OidcIdToken idToken,
            OidcUserInfo userInfo) {
        super(authorities, idToken, userInfo);
        this.userId = userId;
    }

    @Override
    public long userId() {
        return userId;
    }

    /** The account id, so that sessions are indexed by account (never the e-mail). */
    @Override
    public String getName() {
        return Long.toString(userId);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PlatformOidcUser that && userId == that.userId && super.equals(other);
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + Long.hashCode(userId);
    }
}
