package io.github.akulebyakin.qopt.api.security;

import io.github.akulebyakin.qopt.api.user.service.AccountRefusal;
import io.github.akulebyakin.qopt.api.user.service.AccountSignIn;
import io.github.akulebyakin.qopt.api.user.service.IdentityClaims;
import io.github.akulebyakin.qopt.api.user.service.SignedInAccount;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

/**
 * Browser sign-in (ADR 0019): after Spring Security has verified Keycloak's ID token, maps the identity to its
 * platform account with {@link AccountSignIn} (creating it with {@code qopt.security.sign-up-role} for a new Keycloak
 * user, ADR 0067) and builds the principal with the authorities of {@code user_role}.
 * A refusal becomes an {@link OAuth2AuthenticationException} whose error code is the {@link ErrorCode} name;
 * {@link SignInFailureHandler} sends the browser to the sign-in page with it.
 */
@Component
public class PlatformOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final OAuth2UserService<OidcUserRequest, OidcUser> delegate;
    private final AccountSignIn signIn;
    private final SecurityProperties properties;

    @Autowired
    public PlatformOidcUserService(AccountSignIn signIn, SecurityProperties properties) {
        this(new OidcUserService(), signIn, properties);
    }

    PlatformOidcUserService(OAuth2UserService<OidcUserRequest, OidcUser> delegate, AccountSignIn signIn,
            SecurityProperties properties) {
        this.delegate = delegate;
        this.signIn = signIn;
        this.properties = properties;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest request) {
        OidcUser oidcUser = delegate.loadUser(request);
        if (oidcUser == null) {
            throw refused(ErrorCode.UNAUTHENTICATED, "the identity provider returned no user");
        }
        IdentityClaims claims = PlatformAuthorities.claims(oidcUser.getSubject(), oidcUser.getEmail(),
                oidcUser.getEmailVerified());
        if (claims == null) {
            throw refused(ErrorCode.UNAUTHENTICATED, "subject is not a Keycloak user id");
        }
        SignedInAccount account;
        try {
            account = signIn.signInOrSignUp(claims, oidcUser.getFullName(), properties.signUpRole());
        } catch (AccountRefusal refusal) {
            throw refused(refusal.code(), refusal.getMessage());
        }
        return new PlatformOidcUser(account.id(), PlatformAuthorities.of(account), oidcUser.getIdToken(),
                oidcUser.getUserInfo());
    }

    private static OAuth2AuthenticationException refused(ErrorCode code, String message) {
        return new OAuth2AuthenticationException(new OAuth2Error(code.name()), message);
    }
}
