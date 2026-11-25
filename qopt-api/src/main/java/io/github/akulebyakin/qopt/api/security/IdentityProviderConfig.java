package io.github.akulebyakin.qopt.api.security;

import java.util.Map;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Keycloak endpoints with explicit addresses instead of OpenID discovery ({@link OidcProperties}): the browser goes to
 * the issuer address, this service calls the back-channel address, and the issuer of every token is checked against
 * the browser address. Replaces Spring Boot's property-based client registration and JWT decoder, which would fetch
 * the discovery document from the issuer at start-up.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OidcProperties.class)
public class IdentityProviderConfig {

    /** Key of the end-session endpoint in the provider metadata; read by the RP-initiated logout handler. */
    static final String END_SESSION_ENDPOINT = "end_session_endpoint";

    @Bean
    ClientRegistrationRepository clientRegistrationRepository(OidcProperties oidc) {
        return new InMemoryClientRegistrationRepository(keycloakRegistration(oidc));
    }

    /**
     * Resource server of the Bearer chain: keys from the back channel, {@code iss} = browser issuer, plus the default
     * time checks.
     */
    @Bean
    JwtDecoder jwtDecoder(OidcProperties oidc) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(oidc.jwkSetUri()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(oidc.issuerUri()));
        return decoder;
    }

    static ClientRegistration keycloakRegistration(OidcProperties oidc) {
        return ClientRegistration.withRegistrationId(SecurityConfig.REGISTRATION_ID)
                .clientName("Keycloak")
                .clientId(oidc.clientId())
                .clientSecret(oidc.clientSecret())
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/{action}/oauth2/code/{registrationId}")
                .scope(oidc.scopes())
                // the ID token's iss must equal this (OidcIdTokenValidator)
                .issuerUri(oidc.issuerUri())
                .authorizationUri(oidc.authorizationUri())
                .tokenUri(oidc.tokenUri())
                .jwkSetUri(oidc.jwkSetUri())
                .userInfoUri(oidc.userInfoUri())
                .userNameAttributeName(IdTokenClaimNames.SUB)
                .providerConfigurationMetadata(Map.of(END_SESSION_ENDPOINT, oidc.endSessionUri()))
                .build();
    }
}
