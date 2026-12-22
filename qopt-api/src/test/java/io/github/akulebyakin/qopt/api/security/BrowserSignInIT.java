package io.github.akulebyakin.qopt.api.security;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.Browser;
import io.github.akulebyakin.qopt.api.testsupport.IdentityProvider;
import io.github.akulebyakin.qopt.api.testsupport.TestSecrets;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Browser sign-in round trip over real HTTP (ADR 0019): the service sends the browser to Keycloak with PKCE, the user
 * signs in on the realm's login page, the service exchanges the code, maps the identity to its platform account and
 * returns the browser to the application with a session in Redis; {@code POST /logout} ends it.
 */
class BrowserSignInIT extends AbstractApiIT {

    static final String APP = TestSecrets.appUrl();

    @Autowired
    FindByIndexNameSessionRepository<? extends Session> sessions;

    @Autowired
    ClientRegistrationRepository registrations;

    @Test
    void theBrowserUsesTheIssuerAddressAndTheServiceTheBackChannel() {
        // the browser address does not resolve for the service: every sign-in test below proves that the service
        // neither discovers endpoints from the issuer nor calls it (the gap of the Docker Compose stack, B12)
        assertThat(IdentityProvider.issuer()).startsWith("http://" + TestSecrets.KEYCLOAK_BROWSER_HOST + ":");
        ClientRegistration.ProviderDetails provider = registrations.findByRegistrationId("keycloak")
                .getProviderDetails();
        String backChannel = IdentityProvider.serverUrl() + "/realms/" + IdentityProvider.REALM;

        assertThat(provider.getIssuerUri()).isEqualTo(IdentityProvider.issuer());
        assertThat(provider.getAuthorizationUri()).startsWith(IdentityProvider.issuer() + "/");
        assertThat(provider.getTokenUri()).startsWith(backChannel + "/");
        assertThat(provider.getJwkSetUri()).startsWith(backChannel + "/");
        assertThat(provider.getUserInfoEndpoint().getUri()).startsWith(backChannel + "/");
    }

    @Test
    void theAuthorizationRequestUsesPkceAndTheRegisteredRedirectUri() {
        Browser browser = new Browser();

        HttpResponse<String> start = browser.get(APP + SecurityConfig.SIGN_IN_PATH);

        assertThat(start.statusCode()).isEqualTo(302);
        String location = Browser.location(start);
        assertThat(location).startsWith(IdentityProvider.issuer() + "/protocol/openid-connect/auth?");
        Map<String, String> parameters = Browser.queryParameters(location);
        assertThat(parameters).containsEntry("client_id", "qopt-api")
                .containsEntry("response_type", "code")
                .containsEntry("code_challenge_method", "S256")
                .containsEntry("scope", "openid profile email")
                .containsEntry("redirect_uri", APP + "/login/oauth2/code/keycloak")
                .containsKeys("state", "nonce");
        // S256 challenge: 43 characters of base64url
        assertThat(parameters.get("code_challenge")).matches("[A-Za-z0-9_-]{43}");
    }

    @Test
    void signInGivesARedisSessionAndReturnsToTheApplication() {
        UUID subject = IdentityProvider.createUser("timur.lead@example.org", true);
        Browser browser = new Browser();

        HttpResponse<String> last = browser.signIn(APP, "timur.lead@example.org", IdentityProvider.PASSWORD);

        assertThat(last.statusCode()).isEqualTo(302);
        assertThat(Browser.location(last)).isEqualTo(APP + "/");
        String sessionId = sessionId(browser);
        Session session = sessions.findById(sessionId);
        assertThat(session).as("session %s in Redis", sessionId).isNotNull();
        long accountId = accountId("timur.lead@example.org");
        assertThat(sessions.findByPrincipalName(Long.toString(accountId))).containsKey(sessionId);
        // linked by the verified e-mail, last sign-in recorded
        assertThat(ApiDatabase.adminJdbc().queryForObject("SELECT idp_subject FROM user_account WHERE id = ?",
                UUID.class, accountId)).isEqualTo(subject);
        Timestamp lastLogin = ApiDatabase.adminJdbc().queryForObject(
                "SELECT last_login_at FROM user_account WHERE id = ?", Timestamp.class, accountId);
        assertThat(lastLogin.toInstant()).isAfter(java.time.Instant.now().minusSeconds(60));

        HttpResponse<String> current = browser.get(APP + "/api/v1/session");
        assertThat(current.statusCode()).isEqualTo(200);
        assertThat(current.body()).contains("\"id\":" + accountId, "\"displayName\":\"T. L.\"",
                "\"email\":\"timur.lead@example.org\"", "\"roles\":[\"DEVELOPER\",\"TECH_LEAD\"]");
    }

    @Test
    void cookiesAreHttpOnlySecureAndSameSiteLax() {
        IdentityProvider.createUser("Denis.Dev@example.org", true);
        Browser browser = new Browser();
        browser.signIn(APP, "denis.dev@example.org", IdentityProvider.PASSWORD);
        browser.get(APP + "/api/v1/session");

        String session = lastSetCookie(browser, "SESSION");
        assertThat(session).contains("HttpOnly", "Secure", "SameSite=Lax", "Path=/");
        String csrf = lastSetCookie(browser, "XSRF-TOKEN");
        assertThat(csrf).contains("Secure", "SameSite=Lax", "Path=/").doesNotContain("HttpOnly");
    }

    @Test
    void aSecondSignInFindsTheAccountBySubject() {
        UUID subject = IdentityProvider.createUser("dina.dba@example.org", true);
        new Browser().signIn(APP, "dina.dba@example.org", IdentityProvider.PASSWORD);
        // the e-mail changes in Keycloak, and with it the user name (registrationEmailAsUsername); the account is still
        // found by its subject
        var user = IdentityProvider.realm().users().get(subject.toString()).toRepresentation();
        user.setEmail("dina.renamed@example.org");
        IdentityProvider.realm().users().get(subject.toString()).update(user);

        Browser browser = new Browser();
        browser.signIn(APP, "dina.renamed@example.org", IdentityProvider.PASSWORD);

        assertThat(browser.get(APP + "/api/v1/session").body()).contains("\"roles\":[\"DBA\"]",
                "\"email\":\"dina.dba@example.org\"");
    }

    @Test
    void logoutInvalidatesTheRedisSessionAndEndsTheKeycloakSession() {
        IdentityProvider.createUser("olga.admin@example.org", true);
        Browser browser = new Browser();
        browser.signIn(APP, "olga.admin@example.org", IdentityProvider.PASSWORD);
        browser.get(APP + "/api/v1/session");
        String sessionId = sessionId(browser);
        assertThat(sessions.findById(sessionId)).isNotNull();
        String csrf = browser.cookie(APP, "XSRF-TOKEN").orElseThrow();

        // the application's sign-out form: the raw cookie value in the field _csrf
        HttpResponse<String> logout = browser.postForm(APP + "/logout", Map.of("_csrf", csrf));

        assertThat(logout.statusCode()).isEqualTo(302);
        String endSession = Browser.location(logout);
        assertThat(endSession).startsWith(IdentityProvider.issuer() + "/protocol/openid-connect/logout?");
        assertThat(Browser.queryParameters(endSession)).containsEntry("post_logout_redirect_uri", APP + "/")
                .containsKey("id_token_hint");
        assertThat(sessions.findById(sessionId)).as("session after logout").isNull();
        assertThat(browser.get(APP + "/api/v1/session").statusCode()).isEqualTo(204);
        // Keycloak ends its session and returns the browser to the application
        HttpResponse<String> keycloak = browser.get(endSession);
        assertThat(keycloak.statusCode()).isEqualTo(302);
        assertThat(Browser.location(keycloak)).isEqualTo(APP + "/");
        // the next sign-in shows the Keycloak login form again (no single sign-on session left)
        HttpResponse<String> again = browser.get(Browser.location(browser.get(APP + SecurityConfig.SIGN_IN_PATH)));
        assertThat(again.statusCode()).isEqualTo(200);
        assertThat(again.body()).contains("kc-form-login");
    }

    @Test
    void logoutWithoutTheCsrfTokenIsForbiddenAndKeepsTheSession() {
        IdentityProvider.createUser("new.user@example.org", true);
        Browser browser = new Browser();
        browser.signIn(APP, "new.user@example.org", IdentityProvider.PASSWORD);
        String sessionId = sessionId(browser);

        HttpResponse<String> logout = browser.postForm(APP + "/logout", Map.of());

        assertThat(logout.statusCode()).isEqualTo(403);
        assertThat(logout.body()).contains("\"code\":\"FORBIDDEN\"");
        assertThat(sessions.findById(sessionId)).isNotNull();
    }

    @Test
    void aStateChangingApiRequestNeedsTheCsrfHeader() {
        IdentityProvider.createUser("irina.ok@example.org", true);
        ApiDatabase.adminJdbc().update("INSERT INTO user_account (email, full_name) VALUES ('irina.ok@example.org', "
                + "'Irina Okay')");
        Browser browser = new Browser();
        browser.signIn(APP, "irina.ok@example.org", IdentityProvider.PASSWORD);
        browser.get(APP + "/api/v1/session");
        String csrf = browser.cookie(APP, "XSRF-TOKEN").orElseThrow();

        HttpResponse<String> without = browser.postJson(APP + "/api/v1/projects", "{}");
        HttpResponse<String> with = browser.postJson(APP + "/api/v1/projects", "{}", "X-XSRF-TOKEN", csrf);

        assertThat(without.statusCode()).isEqualTo(403);
        assertThat(without.body()).contains("\"code\":\"FORBIDDEN\"");
        // past the CSRF check: no such operation yet (B8), but not a CSRF refusal
        assertThat(with.statusCode()).isNotEqualTo(403);
    }

    private static String lastSetCookie(Browser browser, String name) {
        return browser.setCookieHeaders().stream().filter(header -> header.startsWith(name + "="))
                .reduce((first, second) -> second)
                .orElseThrow(() -> new AssertionError("no " + name + " cookie; received: "
                        + browser.setCookieHeaders()));
    }

    /** Spring Session's cookie holds the Base64 of the session id. */
    private static String sessionId(Browser browser) {
        String cookie = browser.cookie(APP, "SESSION").orElseThrow(
                () -> new AssertionError("no SESSION cookie; received: " + browser.setCookieHeaders()));
        return new String(Base64.getDecoder().decode(cookie), StandardCharsets.UTF_8);
    }

    private static long accountId(String email) {
        return ApiDatabase.adminJdbc().queryForObject("SELECT id FROM user_account WHERE lower(email) = lower(?)",
                Long.class, email);
    }
}
