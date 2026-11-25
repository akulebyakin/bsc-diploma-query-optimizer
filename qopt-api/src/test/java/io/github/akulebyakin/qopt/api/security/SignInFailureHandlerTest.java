package io.github.akulebyakin.qopt.api.security;

import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

import static org.assertj.core.api.Assertions.assertThat;

class SignInFailureHandlerTest {

    private final SignInFailureHandler handler = new SignInFailureHandler("/sign-in");

    @Test
    void aDeactivatedAccountGoesToTheSignInPageWithItsCode() throws Exception {
        assertThat(redirectFor(new OAuth2AuthenticationException(new OAuth2Error("ACCOUNT_DEACTIVATED"))))
                .isEqualTo("/sign-in?error=ACCOUNT_DEACTIVATED");
        assertThat(redirectFor(new OAuth2AuthenticationException(new OAuth2Error("UNAUTHENTICATED"))))
                .isEqualTo("/sign-in?error=UNAUTHENTICATED");
    }

    @Test
    void anyOtherFailureIsUnauthenticatedWithoutDetails() throws Exception {
        assertThat(redirectFor(new OAuth2AuthenticationException(new OAuth2Error("invalid_state_parameter"))))
                .isEqualTo("/sign-in?error=UNAUTHENTICATED");
        assertThat(redirectFor(new BadCredentialsException("secret detail")))
                .isEqualTo("/sign-in?error=UNAUTHENTICATED");
    }

    private String redirectFor(org.springframework.security.core.AuthenticationException exception)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationFailure(new MockHttpServletRequest(), response, exception);
        return response.getRedirectedUrl();
    }
}
