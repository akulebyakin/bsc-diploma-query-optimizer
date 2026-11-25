package io.github.akulebyakin.qopt.api.security;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

import static org.assertj.core.api.Assertions.assertThat;

class IdentityProviderConfigTest {

    @Test
    void theBrowserGoesToTheIssuerAndTheServiceCallsTheBackChannel() {
        OidcProperties oidc = new OidcProperties("http://localhost:8180/realms/qopt", "http://keycloak:8080",
                null, "secret", null);

        ClientRegistration registration = IdentityProviderConfig.keycloakRegistration(oidc);

        assertThat(registration.getRegistrationId()).isEqualTo(SecurityConfig.REGISTRATION_ID);
        assertThat(registration.getClientId()).isEqualTo("qopt-api");
        assertThat(registration.getClientSecret()).isEqualTo("secret");
        assertThat(registration.getClientAuthenticationMethod()).isEqualTo(ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
        assertThat(registration.getAuthorizationGrantType()).isEqualTo(AuthorizationGrantType.AUTHORIZATION_CODE);
        assertThat(registration.getRedirectUri()).isEqualTo("{baseUrl}/{action}/oauth2/code/{registrationId}");
        assertThat(registration.getScopes()).containsExactlyInAnyOrder("openid", "profile", "email");
        ClientRegistration.ProviderDetails provider = registration.getProviderDetails();
        assertThat(provider.getIssuerUri()).isEqualTo("http://localhost:8180/realms/qopt");
        assertThat(provider.getAuthorizationUri())
                .isEqualTo("http://localhost:8180/realms/qopt/protocol/openid-connect/auth");
        assertThat(provider.getConfigurationMetadata()).containsEntry("end_session_endpoint",
                "http://localhost:8180/realms/qopt/protocol/openid-connect/logout");
        assertThat(provider.getTokenUri()).isEqualTo("http://keycloak:8080/realms/qopt/protocol/openid-connect/token");
        assertThat(provider.getJwkSetUri()).isEqualTo("http://keycloak:8080/realms/qopt/protocol/openid-connect/certs");
        assertThat(provider.getUserInfoEndpoint().getUri())
                .isEqualTo("http://keycloak:8080/realms/qopt/protocol/openid-connect/userinfo");
        assertThat(provider.getUserInfoEndpoint().getUserNameAttributeName()).isEqualTo("sub");
    }

    @Test
    void withoutABackChannelUrlEveryEndpointIsOnTheIssuerAddress() {
        OidcProperties oidc = new OidcProperties("https://auth.example.org/realms/qopt/", " ", "qopt-api", "s",
                List.of("openid"));

        ClientRegistration.ProviderDetails provider = IdentityProviderConfig.keycloakRegistration(oidc)
                .getProviderDetails();

        assertThat(provider.getIssuerUri()).isEqualTo("https://auth.example.org/realms/qopt");
        assertThat(provider.getTokenUri())
                .isEqualTo("https://auth.example.org/realms/qopt/protocol/openid-connect/token");
        assertThat(provider.getJwkSetUri())
                .isEqualTo("https://auth.example.org/realms/qopt/protocol/openid-connect/certs");
        assertThat(provider.getAuthorizationUri())
                .isEqualTo("https://auth.example.org/realms/qopt/protocol/openid-connect/auth");
    }

    @Test
    void buildingTheBeansNeedsNoNetwork() {
        // an address that cannot resolve: neither bean may contact it at start-up (no OpenID discovery)
        OidcProperties oidc = new OidcProperties("http://keycloak.invalid:1/realms/qopt", "http://keycloak.invalid:2",
                null, "s", null);
        IdentityProviderConfig config = new IdentityProviderConfig();

        assertThat(config.clientRegistrationRepository(oidc).findByRegistrationId("keycloak")).isNotNull();
        assertThat(config.jwtDecoder(oidc)).isNotNull();
    }
}
