package io.github.akulebyakin.qopt.api.testsupport;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base of the integration tests: the whole service on {@link TestSecrets#APP_PORT} (management port random) against
 * the migrated {@link ApiDatabase}, Keycloak with the realm export ({@link IdentityProvider}), Redis
 * ({@link SessionStore}), Kafka ({@link EventBroker}) and a folder for database copies ({@link SnapshotFolder}),
 * with tracing and metrics on as in production, MockMvc through the real filter chain and the
 * {@link StatementCounter}. All subclasses share one application context, so a setting a single test needs is set
 * here: the N+1 latency, which {@code WorkerWrittenNPlusOneIT} checks.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"management.server.port=0", "qopt.verification.n-plus-one-latency-ms=0.25"})
@AutoConfigureMockMvc
@AutoConfigureTracing
@AutoConfigureMetrics
@Import(StatementCountingConfig.class)
public abstract class AbstractApiIT {

    /** Platform account that tokens of the client {@code qopt-scripts} act as (created by {@link ApiDatabase}). */
    public static final String SCRIPTS_ACCOUNT_EMAIL = ApiDatabase.SCRIPTS_ACCOUNT_EMAIL;

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected StatementCounter statements;

    @DynamicPropertySource
    static void environment(DynamicPropertyRegistry registry) {
        registry.add("server.port", () -> TestSecrets.APP_PORT);
        register(registry);
    }

    /**
     * Database, Redis and Keycloak of the test JVM; also used by the tests with their own context
     * ({@code LoggingIT}, {@code OpenApiContractIT}).
     */
    public static void register(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", ApiDatabase::jdbcUrl);
        registry.add("spring.datasource.username", () -> ApiDatabase.API_USER);
        registry.add("spring.datasource.password", () -> ApiDatabase.API_PASSWORD);
        registry.add("spring.data.redis.host", SessionStore::host);
        registry.add("spring.data.redis.port", SessionStore::port);
        registry.add("spring.data.redis.password", () -> SessionStore.PASSWORD);
        registry.add("spring.kafka.bootstrap-servers", EventBroker::bootstrapServers);
        // the issuer is the browser address, which this service cannot resolve; it calls Keycloak on the back channel
        registry.add("qopt.security.oidc.issuer-uri", IdentityProvider::issuer);
        registry.add("qopt.security.oidc.back-channel-url", IdentityProvider::serverUrl);
        registry.add("qopt.security.oidc.client-secret", () -> IdentityProvider.API_CLIENT_SECRET);
        registry.add("qopt.security.keycloak-admin.server-url", IdentityProvider::serverUrl);
        registry.add("qopt.security.keycloak-admin.client-secret", () -> IdentityProvider.ADMIN_CLIENT_SECRET);
        registry.add("qopt.security.scripts.account-email", () -> SCRIPTS_ACCOUNT_EMAIL);
        registry.add("qopt.security.bootstrap.username", () -> AdminBootstrapSettings.USERNAME);
        registry.add("qopt.security.bootstrap.password", () -> AdminBootstrapSettings.PASSWORD);
        registry.add("qopt.github.api-url", GitHubStub::url);
        registry.add("qopt.github.web-url", GitHubStub::url);
        registry.add("qopt.snapshots.dir", SnapshotFolder::path);
        registry.add("qopt.snapshots.host-dir", () -> "/srv/qopt/snapshots");
        registry.add("qopt.snapshots.upload-dir", SnapshotFolder::uploadPath);
        registry.add("qopt.snapshots.min-free-space", () -> "1MB");
    }

    /** First-administrator settings of the test context (used only when no active administrator exists). */
    public static final class AdminBootstrapSettings {

        public static final String USERNAME = "first.admin@example.org";
        public static final String PASSWORD = "First-Admin-" + TestSecrets.randomHex(4);

        private AdminBootstrapSettings() {
        }
    }
}
