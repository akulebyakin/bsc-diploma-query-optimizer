package io.github.akulebyakin.qopt.api.security;

import java.net.http.HttpResponse;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.Browser;
import io.github.akulebyakin.qopt.api.testsupport.IdentityProvider;
import io.github.akulebyakin.qopt.api.testsupport.TestSecrets;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Keycloak accepts the password, the platform refuses the account (ADR 0019), or creates it (self sign-up, ADR 0067): the browser returns to the application's
 * sign-in page with the reason ({@code /sign-in?error=<code>}) and gets no session.
 */
class SignInRefusalIT extends AbstractApiIT {

    static final String APP = TestSecrets.appUrl();

    @Test
    void aDeactivatedAccountIsRefusedWithAccountDeactivated() {
        IdentityProvider.createUser("irina.former@example.org", true);
        Browser browser = new Browser();

        HttpResponse<String> last = browser.signIn(APP, "irina.former@example.org", IdentityProvider.PASSWORD);

        assertRefused(browser, last, "ACCOUNT_DEACTIVATED");
        // neither linked nor marked as signed in
        assertThat(ApiDatabase.adminJdbc().queryForObject(
                "SELECT idp_subject IS NULL FROM user_account WHERE email = 'irina.former@example.org'",
                Boolean.class)).isTrue();
    }

    @Test
    void aNewIdentitySignsUpAsDeveloper() {
        // self sign-up (ADR 0067): a Keycloak user without platform account gets one with qopt.security.sign-up-role
        UUID subject = IdentityProvider.createUser("stranger@example.org", false);
        Browser browser = new Browser();

        HttpResponse<String> last = browser.signIn(APP, "stranger@example.org", IdentityProvider.PASSWORD);

        assertThat(last.statusCode()).isEqualTo(302);
        assertThat(Browser.location(last)).isEqualTo(APP + "/");
        HttpResponse<String> session = browser.get(APP + "/api/v1/session");
        assertThat(session.statusCode()).isEqualTo(200);
        assertThat(session.body()).contains("\"email\":\"stranger@example.org\"", "\"roles\":[\"DEVELOPER\"]");
        assertThat(ApiDatabase.adminJdbc().queryForObject(
                "SELECT full_name FROM user_account WHERE idp_subject = ?", String.class, subject))
                .isEqualTo("Test User");
    }

    @Test
    void anUnverifiedEmailDoesNotLinkAnExistingAccount() {
        ApiDatabase.adminJdbc().update("INSERT INTO user_account (email, full_name) VALUES "
                + "('unverified@example.org', 'Una Verified')");
        UUID subject = IdentityProvider.createUser("unverified@example.org", false);
        Browser browser = new Browser();

        HttpResponse<String> last = browser.signIn(APP, "unverified@example.org", IdentityProvider.PASSWORD);

        assertRefused(browser, last, "UNAUTHENTICATED");
        assertThat(ApiDatabase.adminJdbc().queryForObject(
                "SELECT count(*) FROM user_account WHERE idp_subject = ?", Integer.class, subject)).isZero();
    }

    @Test
    void anAccountLinkedToAnotherIdentityIsNotTakenOverByEmail() {
        UUID owner = UUID.randomUUID();
        ApiDatabase.adminJdbc().update("INSERT INTO user_account (email, full_name, idp_subject) VALUES "
                + "('taken@example.org', 'Ta Ken', ?)", owner);
        IdentityProvider.createUser("taken@example.org", true);
        Browser browser = new Browser();

        HttpResponse<String> last = browser.signIn(APP, "taken@example.org", IdentityProvider.PASSWORD);

        assertRefused(browser, last, "UNAUTHENTICATED");
        assertThat(ApiDatabase.adminJdbc().queryForObject(
                "SELECT idp_subject FROM user_account WHERE email = 'taken@example.org'", UUID.class))
                .isEqualTo(owner);
    }

    @Test
    void aFailedCallbackGoesToTheSignInPage() {
        Browser browser = new Browser();

        // a callback without a matching authorization request (state unknown to this browser)
        HttpResponse<String> callback = browser.get(APP + "/login/oauth2/code/keycloak?code=x&state=y");

        assertThat(callback.statusCode()).isEqualTo(302);
        assertThat(Browser.location(callback)).isEqualTo(APP + "/sign-in?error=UNAUTHENTICATED");
    }

    private static void assertRefused(Browser browser, HttpResponse<String> last, String code) {
        assertThat(last.statusCode()).isEqualTo(302);
        assertThat(Browser.location(last)).isEqualTo(APP + "/sign-in?error=" + code);
        assertThat(browser.get(APP + "/api/v1/session").statusCode()).isEqualTo(204);
        assertThat(browser.get(APP + "/api/v1/projects").statusCode()).isEqualTo(401);
    }
}
