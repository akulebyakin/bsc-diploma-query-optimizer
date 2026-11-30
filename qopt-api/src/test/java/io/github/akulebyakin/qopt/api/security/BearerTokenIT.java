package io.github.akulebyakin.qopt.api.security;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.IdentityProvider;
import io.github.akulebyakin.qopt.api.testsupport.TestSecrets;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bearer chain for the experiment scripts (ADR 0019): a client-credentials token of {@code qopt-scripts} acts as the
 * configured platform account (role DEVELOPER plus the script-client authority). Stateless: no session, no CSRF.
 */
class BearerTokenIT extends AbstractApiIT {

    static final String APP = TestSecrets.appUrl();

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void aScriptTokenWorksOnAnAllowedEndpointAndIsForbiddenOnAnotherOne() throws Exception {
        String token = scriptsToken();

        HttpResponse<String> analysis = get(AccessProbeController.BASE + "/START_ANALYSIS", token);
        HttpResponse<String> view = get(AccessProbeController.BASE + "/VIEW", token);
        HttpResponse<String> users = get(AccessProbeController.BASE + "/MANAGE_USERS", token);

        assertThat(analysis.statusCode()).isEqualTo(200);
        assertThat(view.statusCode()).isEqualTo(200);
        assertThat(users.statusCode()).isEqualTo(403);
        assertThat(users.body()).contains("\"code\":\"FORBIDDEN\"");
        assertThat(analysis.headers().firstValue("Set-Cookie")).as("stateless").isEmpty();
        // the script account is linked to the client's service account on first use
        UUID subject = IdentityProvider.serviceAccountSubject("qopt-scripts");
        assertThat(ApiDatabase.adminJdbc().queryForObject("SELECT idp_subject FROM user_account WHERE email = ?",
                UUID.class, SCRIPTS_ACCOUNT_EMAIL)).isEqualTo(subject);
    }

    @Test
    void aScriptTokenActsAsItsAccountAlsoWhenAPersonIsLinkedToIt() throws Exception {
        // addUser links every new account to its own Keycloak user at once; the documented setup (an account added by
        // an administrator, its e-mail in QOPT_SCRIPTS_ACCOUNT_EMAIL) answered 401 before ADR 0037
        UUID previous = ApiDatabase.adminJdbc().queryForObject(
                "SELECT idp_subject FROM user_account WHERE email = ?", UUID.class, SCRIPTS_ACCOUNT_EMAIL);
        UUID person = UUID.randomUUID();
        ApiDatabase.adminJdbc().update("UPDATE user_account SET idp_subject = ? WHERE email = ?", person,
                SCRIPTS_ACCOUNT_EMAIL);
        try {
            HttpResponse<String> session = get("/api/v1/session", scriptsToken());

            assertThat(session.statusCode()).isEqualTo(200);
            assertThat(ApiDatabase.adminJdbc().queryForObject("SELECT idp_subject FROM user_account WHERE email = ?",
                    UUID.class, SCRIPTS_ACCOUNT_EMAIL)).as("the person's link is kept").isEqualTo(person);
        } finally {
            ApiDatabase.adminJdbc().update("UPDATE user_account SET idp_subject = ? WHERE email = ?", previous,
                    SCRIPTS_ACCOUNT_EMAIL);
        }
    }

    @Test
    void aScriptTokenReadsTheSessionOfItsAccount() throws Exception {
        HttpResponse<String> session = get("/api/v1/session", scriptsToken());

        assertThat(session.statusCode()).isEqualTo(200);
        assertThat(session.body()).contains("\"email\":\"" + SCRIPTS_ACCOUNT_EMAIL + "\"", "\"roles\":[\"DEVELOPER\"]");
    }

    @Test
    void aStateChangingRequestWithATokenNeedsNoCsrfToken() throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(APP + "/api/v1/projects"))
                .header("Authorization", "Bearer " + scriptsToken())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build(), HttpResponse.BodyHandlers.ofString());

        // no such operation yet (B8); the point is that it is not refused for a missing CSRF token
        assertThat(response.statusCode()).isNotIn(401, 403);
    }

    @Test
    void aTokenOfAnotherClientIsRefused() throws Exception {
        String adminToken = IdentityProvider.clientToken("qopt-api-admin", IdentityProvider.ADMIN_CLIENT_SECRET);

        HttpResponse<String> response = get(AccessProbeController.BASE + "/VIEW", adminToken);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("\"code\":\"UNAUTHENTICATED\"");
    }

    @Test
    void anInvalidTokenIsRefusedWithProblemDetails() throws Exception {
        HttpResponse<String> response = get("/api/v1/session", "not-a-jwt");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
        assertThat(response.body()).contains("\"code\":\"UNAUTHENTICATED\"");
    }

    @Test
    void aTokenOutsideTheApiIsRefused() throws Exception {
        assertThat(get("/v3/api-docs", scriptsToken()).statusCode()).isEqualTo(403);
    }

    private static String scriptsToken() {
        return IdentityProvider.clientToken("qopt-scripts", IdentityProvider.SCRIPTS_CLIENT_SECRET);
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(APP + path)).header("Authorization", "Bearer " + token)
                .GET().build(), HttpResponse.BodyHandlers.ofString());
    }
}
