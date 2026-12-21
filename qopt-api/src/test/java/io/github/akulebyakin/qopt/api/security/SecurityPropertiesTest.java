package io.github.akulebyakin.qopt.api.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityPropertiesTest {

    @Test
    void defaultsMatchTheRealmAndTheApplication() {
        SecurityProperties properties = new SecurityProperties(null, " ", null, null, null, null, null);

        assertThat(properties.signInPage()).isEqualTo("/sign-in");
        assertThat(properties.afterSignIn()).isEqualTo("/");
        assertThat(properties.afterSignOut()).isEqualTo("{baseUrl}/");
        assertThat(properties.scripts().clientId()).isEqualTo("qopt-scripts");
        assertThat(properties.scripts().accountEmail()).isNull();
        assertThat(properties.keycloakAdmin().realm()).isEqualTo("qopt");
        assertThat(properties.keycloakAdmin().clientId()).isEqualTo("qopt-api-admin");
        assertThat(properties.keycloakAdmin().configured()).isFalse();
        assertThat(properties.bootstrap().requested()).isFalse();
    }

    @Test
    void blankValuesFromTheEnvironmentCountAsUnset() {
        SecurityProperties.Bootstrap bootstrap = new SecurityProperties.Bootstrap("", "secret-password");
        SecurityProperties.KeycloakAdmin admin = new SecurityProperties.KeycloakAdmin("http://kc:8080", null, null,
                "");

        assertThat(bootstrap.requested()).isFalse();
        assertThat(admin.configured()).isFalse();
        assertThat(new SecurityProperties.KeycloakAdmin("http://kc:8080", null, null, "s").configured()).isTrue();
        assertThat(new SecurityProperties.Bootstrap("a@example.org", "p").requested()).isTrue();
    }

    @Test
    void secretsAreNeverPrinted() {
        assertThat(new SecurityProperties.Bootstrap("a@example.org", "very-secret").toString())
                .doesNotContain("very-secret").contains("***");
        assertThat(new SecurityProperties.Bootstrap(null, null).toString()).contains("unset");
        assertThat(new SecurityProperties.KeycloakAdmin("http://kc", null, null, "very-secret").toString())
                .doesNotContain("very-secret").contains("***");
        assertThat(new SecurityProperties.KeycloakAdmin(null, null, null, null).toString()).contains("unset");
        assertThat(new KeycloakAdminClient.NewIdentityUser("a@example.org", "A", "B", "very-secret").toString())
                .doesNotContain("very-secret").doesNotContain("a@example.org");
    }
}
