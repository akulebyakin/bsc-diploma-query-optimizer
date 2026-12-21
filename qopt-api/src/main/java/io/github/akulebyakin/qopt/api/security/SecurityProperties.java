package io.github.akulebyakin.qopt.api.security;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of sign-in and user administration ({@code qopt.security.*}, ADR 0019). The Keycloak endpoints of the OAuth
 * client and the resource server are {@link OidcProperties} ({@code qopt.security.oidc.*}).
 *
 * @param signInPage    route of the single page application's sign-in page; refusals are sent to
 *                      {@code <signInPage>?error=<code>}
 * @param afterSignIn   where the browser goes after a successful sign-in (the application restores the page it saved)
 * @param afterSignOut  where Keycloak returns the browser after sign-out; must equal the post-logout redirect URI of
 *                      the client {@code qopt-api} in the realm ({@code {baseUrl}} is resolved from the request)
 * @param scripts       the experiment script client
 * @param keycloakAdmin the Keycloak Admin API client
 * @param bootstrap     the first administrator
 * @param signUpRole    role of an account created at the first browser sign-in of a Keycloak user without account
 *                      (self sign-up, ADR 0067); {@code null} = such a user is refused
 */
@ConfigurationProperties("qopt.security")
public record SecurityProperties(String signInPage, String afterSignIn, String afterSignOut, Scripts scripts,
        KeycloakAdmin keycloakAdmin, Bootstrap bootstrap, PlatformRole signUpRole) {

    public SecurityProperties {
        signInPage = orDefault(signInPage, "/sign-in");
        afterSignIn = orDefault(afterSignIn, "/");
        afterSignOut = orDefault(afterSignOut, "{baseUrl}/");
        scripts = scripts == null ? new Scripts(null, null) : scripts;
        keycloakAdmin = keycloakAdmin == null ? new KeycloakAdmin(null, null, null, null) : keycloakAdmin;
        bootstrap = bootstrap == null ? new Bootstrap(null, null) : bootstrap;
    }

    /**
     * @param clientId     Keycloak client of the experiment scripts (claim {@code azp} of their tokens)
     * @param accountEmail e-mail of the platform account that the script client acts as; linked to the service
     *                     account's subject on first use; empty = script tokens need an already linked account
     */
    public record Scripts(String clientId, String accountEmail) {

        public Scripts {
            clientId = orDefault(clientId, "qopt-scripts");
            accountEmail = blankToNull(accountEmail);
        }
    }

    /**
     * @param serverUrl    base URL of Keycloak as seen from this service, e.g. {@code http://keycloak:8080}
     * @param realm        realm of the platform users
     * @param clientId     client with the realm-management roles {@code manage-users} and {@code view-users}
     * @param clientSecret its secret (environment only)
     */
    public record KeycloakAdmin(String serverUrl, String realm, String clientId, String clientSecret) {

        public KeycloakAdmin {
            realm = orDefault(realm, "qopt");
            clientId = orDefault(clientId, "qopt-api-admin");
            serverUrl = blankToNull(serverUrl);
            clientSecret = blankToNull(clientSecret);
        }

        /** True when the Admin API can be called. */
        public boolean configured() {
            return serverUrl != null && clientSecret != null;
        }

        @Override
        public String toString() {
            // never print the secret
            return "KeycloakAdmin[serverUrl=" + serverUrl + ", realm=" + realm + ", clientId=" + clientId
                    + ", clientSecret=" + (clientSecret == null ? "unset" : "***") + "]";
        }
    }

    /**
     * @param username e-mail of the first administrator ({@code QOPT_ADMIN_USER})
     * @param password temporary password of the first administrator ({@code QOPT_ADMIN_PASSWORD}); Keycloak asks for a
     *                 new one at the first sign-in
     */
    public record Bootstrap(String username, String password) {

        public Bootstrap {
            username = blankToNull(username);
            password = blankToNull(password);
        }

        /** True when both values are set. */
        public boolean requested() {
            return username != null && password != null;
        }

        @Override
        public String toString() {
            // never print the password
            return "Bootstrap[username=" + username + ", password=" + (password == null ? "unset" : "***") + "]";
        }
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
