package io.github.akulebyakin.qopt.api.security;

import java.net.URI;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The Keycloak realm as OpenID provider of the browser sign-in and of the script tokens ({@code qopt.security.oidc.*},
 * ADR 0019). Two addresses, because the browser and this service may reach Keycloak differently:
 * <ul>
 *   <li>the <b>issuer</b> ({@code QOPT_OIDC_ISSUER_URI}) is the realm address in the browser, e.g.
 *       {@code http://localhost:8180/realms/qopt}; the browser is sent to its authorization and end-session
 *       endpoints, and every token must carry it as {@code iss};</li>
 *   <li>the <b>back-channel URL</b> ({@code QOPT_KEYCLOAK_URL}) is the Keycloak base address as this service sees it,
 *       e.g. {@code http://keycloak:8080} inside Docker Compose; token, key set and user-info calls go there. Keycloak
 *       answers them with the browser issuer when it runs with {@code KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true}.</li>
 * </ul>
 * No endpoint is discovered from the issuer at start-up: a container cannot reach {@code localhost} of the host. In
 * production both addresses may be the public one; then the back-channel URL can stay empty.
 *
 * @param issuerUri      realm address in the browser and expected {@code iss} of every token
 * @param backChannelUrl Keycloak base address as seen from this service; empty = the issuer's own address
 * @param clientId       confidential client of the browser sign-in
 * @param clientSecret   its secret (environment only)
 * @param scopes         scopes of the authorization request
 */
@ConfigurationProperties("qopt.security.oidc")
public record OidcProperties(String issuerUri, String backChannelUrl, String clientId, String clientSecret,
        List<String> scopes) {

    static final String DEFAULT_ISSUER = "http://localhost:8180/realms/qopt";
    private static final String PROTOCOL = "/protocol/openid-connect";

    public OidcProperties {
        issuerUri = stripTrailingSlash(orDefault(issuerUri, DEFAULT_ISSUER));
        backChannelUrl = backChannelUrl == null || backChannelUrl.isBlank() ? null : stripTrailingSlash(backChannelUrl);
        clientId = orDefault(clientId, "qopt-api");
        clientSecret = clientSecret == null || clientSecret.isBlank() ? null : clientSecret;
        scopes = scopes == null || scopes.isEmpty() ? List.of("openid", "profile", "email") : List.copyOf(scopes);
    }

    /**
     * The realm address as this service reaches it: the back-channel URL followed by the issuer's path
     * ({@code http://keycloak:8080} + {@code /realms/qopt}), or the issuer itself when no back-channel URL is set.
     */
    public String backChannelIssuer() {
        if (backChannelUrl == null) {
            return issuerUri;
        }
        return backChannelUrl + URI.create(issuerUri).getRawPath();
    }

    /** Browser: start of the sign-in. */
    public String authorizationUri() {
        return issuerUri + PROTOCOL + "/auth";
    }

    /** Browser: OIDC RP-initiated logout. */
    public String endSessionUri() {
        return issuerUri + PROTOCOL + "/logout";
    }

    /** Back channel: code exchange. */
    public String tokenUri() {
        return backChannelIssuer() + PROTOCOL + "/token";
    }

    /** Back channel: signing keys of ID and access tokens. */
    public String jwkSetUri() {
        return backChannelIssuer() + PROTOCOL + "/certs";
    }

    /** Back channel: user-info endpoint. */
    public String userInfoUri() {
        return backChannelIssuer() + PROTOCOL + "/userinfo";
    }

    @Override
    public String toString() {
        // never print the secret
        return "OidcProperties[issuerUri=" + issuerUri + ", backChannelUrl=" + backChannelUrl + ", clientId="
                + clientId + ", clientSecret=" + (clientSecret == null ? "unset" : "***") + ", scopes=" + scopes + "]";
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
