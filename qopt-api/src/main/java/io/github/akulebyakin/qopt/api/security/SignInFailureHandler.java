package io.github.akulebyakin.qopt.api.security;

import java.io.IOException;
import java.util.Set;

import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Where a failed browser sign-in goes (contract description, ADR 0019): back to the single page application's sign-in
 * page with the reason, {@code /sign-in?error=ACCOUNT_DEACTIVATED} for a deactivated account and
 * {@code /sign-in?error=UNAUTHENTICATED} for an unknown account or any other failure (Keycloak error, expired
 * authorization request). The reason never contains exception text.
 */
public class SignInFailureHandler implements AuthenticationFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(SignInFailureHandler.class);

    private static final Set<String> SHOWN = Set.of(ErrorCode.ACCOUNT_DEACTIVATED.name(),
            ErrorCode.UNAUTHENTICATED.name());

    private final String signInPage;
    private final RedirectStrategy redirects = new DefaultRedirectStrategy();

    public SignInFailureHandler(String signInPage) {
        this.signInPage = signInPage;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        String code = codeOf(exception);
        log.info("Browser sign-in failed: {}", code);
        redirects.sendRedirect(request, response,
                UriComponentsBuilder.fromUriString(signInPage).queryParam("error", code).build().toUriString());
    }

    static String codeOf(AuthenticationException exception) {
        if (exception instanceof OAuth2AuthenticationException oauth
                && SHOWN.contains(oauth.getError().getErrorCode())) {
            return oauth.getError().getErrorCode();
        }
        return ErrorCode.UNAUTHENTICATED.name();
    }
}
