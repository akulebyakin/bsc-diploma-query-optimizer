package io.github.akulebyakin.qopt.api.security;

import java.util.Collection;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Bearer principal: a verified token of the script client with the platform account it acts as. */
public class PlatformJwtAuthentication extends JwtAuthenticationToken implements PlatformIdentity {

    private static final long serialVersionUID = 1L;

    private final long userId;

    public PlatformJwtAuthentication(Jwt jwt, Collection<? extends GrantedAuthority> authorities, long userId) {
        super(jwt, authorities, Long.toString(userId));
        this.userId = userId;
    }

    @Override
    public long userId() {
        return userId;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PlatformJwtAuthentication that && userId == that.userId && super.equals(other);
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + Long.hashCode(userId);
    }
}
