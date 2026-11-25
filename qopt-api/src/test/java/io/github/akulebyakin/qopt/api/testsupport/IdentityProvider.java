package io.github.akulebyakin.qopt.api.testsupport;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import jakarta.ws.rs.core.Response;

import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.testcontainers.utility.MountableFile;

/**
 * Keycloak 26.8.2 (the version of {@code deploy/keycloak}) with the realm export {@code realm-qopt.json} and the login
 * theme, client secrets and redirect URIs from the environment as in production. One container per test JVM. Users
 * are created through the master realm's administrator, outside the code under test.
 */
public final class IdentityProvider {

    public static final String REALM = "qopt";
    public static final String API_CLIENT_SECRET = TestSecrets.randomHex(32);
    public static final String SCRIPTS_CLIENT_SECRET = TestSecrets.randomHex(32);
    public static final String ADMIN_CLIENT_SECRET = TestSecrets.randomHex(32);
    /** A password that satisfies the realm's policy (length 12, not the user name). */
    public static final String PASSWORD = "Correct-Horse-" + TestSecrets.randomHex(4);

    static final Path THEME = Path.of("..", "deploy", "keycloak", "themes", "qopt");

    // the image of deploy/keycloak/compose.keycloak.yml (Docker Hub; quay.io is not reachable from every build host)
    @SuppressWarnings("resource")
    private static final KeycloakContainer KEYCLOAK = new KeycloakContainer("keycloak/keycloak:26.8.2")
            .withRealmImportFile("keycloak/realm-qopt.json")
            .withCopyFileToContainer(MountableFile.forHostPath(THEME), "/opt/keycloak/themes/qopt")
            .withEnv("QOPT_API_CLIENT_SECRET", API_CLIENT_SECRET)
            .withEnv("QOPT_API_REDIRECT_URI", TestSecrets.appUrl() + "/login/oauth2/code/keycloak")
            .withEnv("QOPT_API_POST_LOGOUT_REDIRECT_URI", TestSecrets.appUrl() + "/")
            .withEnv("QOPT_SCRIPTS_CLIENT_SECRET", SCRIPTS_CLIENT_SECRET)
            .withEnv("QOPT_API_ADMIN_CLIENT_SECRET", ADMIN_CLIENT_SECRET)
            .withEnv("GRAFANA_CLIENT_SECRET", TestSecrets.randomHex(32))
            .withEnv("GRAFANA_REDIRECT_URI", "http://localhost:3000/login/generic_oauth")
            .withEnv("GRAFANA_POST_LOGOUT_REDIRECT_URI", "http://localhost:3000/")
            // as in docker-compose.yml: the issuer is the browser address, requests on another address (the back
            // channel of the service, the admin client) get back-channel endpoints on that address
            .withEnv("KC_HOSTNAME", browserUrl())
            .withEnv("KC_HOSTNAME_BACKCHANNEL_DYNAMIC", "true");

    private static Keycloak admin;

    static {
        KEYCLOAK.setPortBindings(List.of(TestSecrets.KEYCLOAK_PORT + ":8080"));
        KEYCLOAK.start();
    }

    private IdentityProvider() {
    }

    /** Base URL of Keycloak as the service reaches it (back channel), e.g. {@code http://localhost:32768}. */
    public static String serverUrl() {
        return KEYCLOAK.getAuthServerUrl();
    }

    /** Base URL of Keycloak in the browser; resolvable only by {@link Browser}. */
    public static String browserUrl() {
        return "http://" + TestSecrets.KEYCLOAK_BROWSER_HOST + ":" + TestSecrets.KEYCLOAK_PORT;
    }

    /** Issuer of realm {@code qopt}: the browser address, as in production. */
    public static String issuer() {
        return browserUrl() + "/realms/" + REALM;
    }

    /** Creates a user that can sign in with {@link #PASSWORD} and returns its subject. */
    public static UUID createUser(String email, boolean emailVerified) {
        UserRepresentation user = new UserRepresentation();
        user.setUsername(email.toLowerCase(java.util.Locale.ROOT));
        user.setEmail(email);
        user.setEmailVerified(emailVerified);
        user.setFirstName("Test");
        user.setLastName("User");
        user.setEnabled(true);
        CredentialRepresentation password = new CredentialRepresentation();
        password.setType(CredentialRepresentation.PASSWORD);
        password.setValue(PASSWORD);
        password.setTemporary(false);
        user.setCredentials(List.of(password));
        try (Response response = realm().users().create(user)) {
            return UUID.fromString(CreatedResponseUtil.getCreatedId(response));
        }
    }

    /** Subject of the service-account user of a client (the {@code sub} of its client-credentials tokens). */
    public static UUID serviceAccountSubject(String clientId) {
        String id = realm().clients().findByClientId(clientId).getFirst().getId();
        return UUID.fromString(realm().clients().get(id).getServiceAccountUser().getId());
    }

    /** A client-credentials access token of a client of realm {@code qopt}. */
    public static String clientToken(String clientId, String secret) {
        return KEYCLOAK.getClientCredentialsToken(REALM, clientId, secret);
    }

    /** Admin API of realm {@code qopt} as the master administrator. */
    public static synchronized RealmResource realm() {
        if (admin == null) {
            admin = KEYCLOAK.getKeycloakAdminClient();
        }
        return admin.realm(REALM);
    }
}
