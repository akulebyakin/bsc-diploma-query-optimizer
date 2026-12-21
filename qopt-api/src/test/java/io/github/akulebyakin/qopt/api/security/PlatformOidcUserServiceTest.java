package io.github.akulebyakin.qopt.api.security;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.user.service.AccountRefusal;
import io.github.akulebyakin.qopt.api.user.service.AccountSignIn;
import io.github.akulebyakin.qopt.api.user.service.IdentityClaims;
import io.github.akulebyakin.qopt.api.user.service.SignedInAccount;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import org.junit.jupiter.api.Test;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlatformOidcUserServiceTest {

    static final UUID SUBJECT = UUID.randomUUID();

    @SuppressWarnings("unchecked")
    private final OAuth2UserService<OidcUserRequest, OidcUser> delegate = mock(OAuth2UserService.class);
    private final AccountSignIn signIn = mock(AccountSignIn.class);
    private final PlatformOidcUserService service = new PlatformOidcUserService(delegate, signIn,
            new SecurityProperties(null, null, null, null, null, null, PlatformRole.DEVELOPER));

    @Test
    void buildsThePrincipalWithTheAccountIdAndTheAuthoritiesOfItsRoles() {
        when(delegate.loadUser(any())).thenReturn(oidcUser(SUBJECT.toString(), true));
        when(signIn.signInOrSignUp(any(), any(), any()))
                .thenReturn(new SignedInAccount(3, Set.of(PlatformRole.TECH_LEAD, PlatformRole.DEVELOPER)));

        OidcUser user = service.loadUser(mock(OidcUserRequest.class));

        assertThat(user).isInstanceOfSatisfying(PlatformOidcUser.class, platform -> {
            assertThat(platform.userId()).isEqualTo(3);
            assertThat(platform.getName()).isEqualTo("3");
        });
        assertThat(user.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly(Roles.DEVELOPER, Roles.TECH_LEAD);
        assertThat(user.getIdToken().getTokenValue()).isEqualTo("id-token");
        verify(signIn).signInOrSignUp(new IdentityClaims(SUBJECT, "user@example.org", true), null,
                PlatformRole.DEVELOPER);
    }

    @Test
    void aRefusalBecomesAnOAuthErrorWithTheCode() {
        when(delegate.loadUser(any())).thenReturn(oidcUser(SUBJECT.toString(), false));
        when(signIn.signInOrSignUp(any(), any(), any()))
                .thenThrow(new AccountRefusal(ErrorCode.ACCOUNT_DEACTIVATED, "deactivated"));

        assertThatThrownBy(() -> service.loadUser(mock(OidcUserRequest.class)))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        e -> assertThat(e.getError().getErrorCode()).isEqualTo("ACCOUNT_DEACTIVATED"));
    }

    @Test
    void aSubjectThatIsNoUuidIsRefused() {
        when(delegate.loadUser(any())).thenReturn(oidcUser("someone", true));

        assertThatThrownBy(() -> service.loadUser(mock(OidcUserRequest.class)))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        e -> assertThat(e.getError().getErrorCode()).isEqualTo("UNAUTHENTICATED"));
        verifyNoInteractions(signIn);
    }

    @Test
    void principalsAreEqualOnlyForTheSameAccount() {
        OidcIdToken token = idToken(SUBJECT.toString(), true);
        PlatformOidcUser one = new PlatformOidcUser(1, List.of(), token, null);

        assertThat(one).isEqualTo(new PlatformOidcUser(1, List.of(), token, null))
                .hasSameHashCodeAs(new PlatformOidcUser(1, List.of(), token, null))
                .isNotEqualTo(new PlatformOidcUser(2, List.of(), token, null));
    }

    static OidcUser oidcUser(String subject, boolean verified) {
        return new DefaultOidcUser(List.of(), idToken(subject, verified));
    }

    static OidcIdToken idToken(String subject, boolean verified) {
        return new OidcIdToken("id-token", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("sub", subject, "email", "user@example.org", "email_verified", verified,
                        "iss", "http://localhost/realms/qopt"));
    }
}
