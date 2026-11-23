package io.github.akulebyakin.qopt.platform.security;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

/**
 * Turns a failed sign-in into the message IDs of SCR-01 (UX specification 5.2, 5.11) and redirects back to the
 * sign-in page with {@code ?error=<ids>}. Field checks come first (V-01, V-02, V-03), then ERR-02 for a deactivated
 * account (only reached after a correct password, see {@link SecurityConfig}) and ERR-01 for everything else, so the
 * page never says which of e-mail or password was wrong. The typed e-mail is kept in the session for one request so
 * the user does not have to type it again; the password never is.
 */
class LoginFailureHandler implements AuthenticationFailureHandler {

    static final String EMAIL_ATTRIBUTE = "qopt.login.email";

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        String email = request.getParameter("email") == null ? "" : request.getParameter("email").strip();
        String password = request.getParameter("password") == null ? "" : request.getParameter("password");
        List<String> codes = new ArrayList<>();
        if (email.isEmpty()) {
            codes.add("V-01");
        } else if (!AdminUserConfig.EMAIL.matcher(email).matches() || email.length() > 254) {
            codes.add("V-02");
        }
        if (password.isEmpty()) {
            codes.add("V-03");
        }
        if (codes.isEmpty()) {
            codes.add(exception instanceof DisabledException ? "ERR-02" : "ERR-01");
        }
        request.getSession().setAttribute(EMAIL_ATTRIBUTE, email);
        response.sendRedirect(request.getContextPath() + SecurityConfig.LOGIN_PAGE + "?error=" + String.join(",", codes));
    }
}
