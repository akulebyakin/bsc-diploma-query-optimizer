package io.github.akulebyakin.qopt.api.security;

import java.net.http.HttpResponse;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.Browser;
import io.github.akulebyakin.qopt.api.testsupport.IdentityProvider;
import io.github.akulebyakin.qopt.api.testsupport.TestSecrets;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/** Ending all sessions of an account (for deactivation and role changes in user administration). */
class PlatformSessionsIT extends AbstractApiIT {

    static final String APP = TestSecrets.appUrl();

    @Autowired
    PlatformSessions sessions;

    @Test
    void endsEverySessionOfTheAccountAndNoOther() {
        ApiDatabase.adminJdbc().update("INSERT INTO user_account (email, full_name) VALUES "
                + "('two.browsers@example.org', 'Two Browsers')");
        IdentityProvider.createUser("two.browsers@example.org", true);
        Browser first = new Browser();
        Browser second = new Browser();
        first.signIn(APP, "two.browsers@example.org", IdentityProvider.PASSWORD);
        second.signIn(APP, "two.browsers@example.org", IdentityProvider.PASSWORD);
        long id = ApiDatabase.adminJdbc().queryForObject(
                "SELECT id FROM user_account WHERE email = 'two.browsers@example.org'", Long.class);
        assertThat(status(first)).isEqualTo(200);

        assertThat(sessions.endAll(id)).isEqualTo(2);

        assertThat(status(first)).isEqualTo(204);
        assertThat(status(second)).isEqualTo(204);
        assertThat(sessions.endAll(id)).isZero();
    }

    private static int status(Browser browser) {
        HttpResponse<String> response = browser.get(APP + "/api/v1/session");
        return response.statusCode();
    }
}
