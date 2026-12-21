package io.github.akulebyakin.qopt.api.security;

import java.util.List;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * An accepted agent key (ADR 0063): acts as its owner's platform account with the owner's current roles. Reaches only
 * the MCP endpoint; what the key's scope allows is checked there.
 */
public class AgentKeyAuthentication extends AbstractAuthenticationToken implements PlatformIdentity {

    private static final long serialVersionUID = 1L;

    private final transient AgentPrincipal principal;

    public AgentKeyAuthentication(AgentPrincipal principal) {
        super(authorities(principal));
        this.principal = principal;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public AgentPrincipal getPrincipal() {
        return principal;
    }

    @Override
    public String getName() {
        return Long.toString(principal.userId());
    }

    @Override
    public long userId() {
        return principal.userId();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AgentKeyAuthentication that && principal.equals(that.principal)
                && super.equals(other);
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + principal.hashCode();
    }

    private static List<GrantedAuthority> authorities(AgentPrincipal principal) {
        return java.util.Arrays.stream(PlatformRole.values()).filter(principal.roles()::contains)
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority(Roles.authority(role))).toList();
    }
}
