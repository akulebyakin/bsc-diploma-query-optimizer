package io.github.akulebyakin.qopt.api.testsupport;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.Cookie;

import io.github.akulebyakin.qopt.api.security.PlatformOidcUser;
import io.github.akulebyakin.qopt.api.security.Roles;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/** MockMvc requests as a signed-in browser user (the principal that {@code PlatformOidcUserService} builds). */
public final class SignedIn {

    private SignedIn() {
    }

    /** Browser authentication of the account with the given roles. */
    public static OAuth2AuthenticationToken token(long userId, PlatformRole... roles) {
        List<GrantedAuthority> authorities = Arrays.stream(roles)
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority(Roles.authority(role))).toList();
        OidcIdToken idToken = new OidcIdToken("id-token", Instant.now(), Instant.now().plusSeconds(300),
                Map.of("sub", UUID.randomUUID().toString(), "iss", "http://localhost/realms/qopt"));
        PlatformOidcUser user = new PlatformOidcUser(userId, authorities, idToken, null);
        return new OAuth2AuthenticationToken(user, authorities, "keycloak");
    }

    public static RequestPostProcessor as(long userId, PlatformRole... roles) {
        return authentication(token(userId, roles));
    }

    /**
     * A valid CSRF token as the application sends it: the same value in the cookie {@code XSRF-TOKEN} and the header
     * {@code X-XSRF-TOKEN}. Use this instead of Spring Security's {@code csrf()} post-processor, which replaces the
     * filter chain's token repository with a session-based one for the rest of the shared test context.
     */
    public static RequestPostProcessor csrfToken() {
        return request -> {
            String token = UUID.randomUUID().toString();
            SessionCookie.add(request, new Cookie("XSRF-TOKEN", token));
            request.addHeader("X-XSRF-TOKEN", token);
            return request;
        };
    }
}
