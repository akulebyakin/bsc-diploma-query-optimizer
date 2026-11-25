package io.github.akulebyakin.qopt.api.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OidcPropertiesTest {

    @Test
    void defaultsAreTheLocalRealmAndTheClientOfTheBrowserSignIn() {
        OidcProperties oidc = new OidcProperties(null, null, " ", "", null);

        assertThat(oidc.issuerUri()).isEqualTo("http://localhost:8180/realms/qopt");
        assertThat(oidc.backChannelUrl()).isNull();
        assertThat(oidc.backChannelIssuer()).isEqualTo(oidc.issuerUri());
        assertThat(oidc.clientId()).isEqualTo("qopt-api");
        assertThat(oidc.clientSecret()).isNull();
        assertThat(oidc.scopes()).containsExactly("openid", "profile", "email");
    }

    @Test
    void theBackChannelKeepsTheIssuersPath() {
        OidcProperties oidc = new OidcProperties("https://auth.example.org/kc/realms/qopt", "http://keycloak:8080/",
                null, null, null);

        assertThat(oidc.backChannelIssuer()).isEqualTo("http://keycloak:8080/kc/realms/qopt");
        assertThat(oidc.userInfoUri()).isEqualTo("http://keycloak:8080/kc/realms/qopt/protocol/openid-connect/userinfo");
        assertThat(oidc.endSessionUri()).isEqualTo("https://auth.example.org/kc/realms/qopt/protocol/openid-connect/logout");
    }

    @Test
    void theSecretIsNeverPrinted() {
        assertThat(new OidcProperties(null, null, null, "very-secret", null).toString())
                .doesNotContain("very-secret").contains("***");
        assertThat(new OidcProperties(null, null, null, null, null).toString()).contains("clientSecret=unset");
    }
}
