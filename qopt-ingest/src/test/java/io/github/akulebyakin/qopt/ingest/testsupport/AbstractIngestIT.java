package io.github.akulebyakin.qopt.ingest.testsupport;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;

import io.github.akulebyakin.qopt.protocol.Protocol;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.Container;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * The ingest service on real infrastructure (Testcontainers): PostgreSQL 18.0, Kafka (KRaft, one broker) and Redis.
 * The containers are shared by all integration tests of the JVM; tables and the Redis cache are emptied before each
 * test. The service runs on random HTTP and management ports and is called over HTTP, like a collector.
 * <p>
 * The database is set up as in production (docs/database/security.md): the container superuser runs
 * {@code docs/database/sql/01_roles.sql}, Flyway (test scope only, from qopt-migrate) migrates as {@code app_admin},
 * and the service connects with its own login role {@code qopt_ingest} (member of {@code svc_ingest}, migration V14).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0",
        "qopt.ingest.max-statements=50",
        "qopt.ingest.max-body-size=64KB"})
public abstract class AbstractIngestIT {

    public static final String DB_ADMIN_USER = "app_admin";
    public static final String DB_INGEST_USER = "qopt_ingest";
    // passwords of the platform roles: random per test JVM, like the values from .env in production
    public static final String DB_ADMIN_PASSWORD = randomPassword();
    public static final String DB_INGEST_PASSWORD = randomPassword();
    static final String DB_REPORT_PASSWORD = randomPassword();

    static final Path ROLES_SCRIPT = Path.of("..", "docs", "database", "sql", "01_roles.sql");

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.0")
            .withCopyFileToContainer(MountableFile.forHostPath(ROLES_SCRIPT), "/qopt-sql/01_roles.sql");
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.1");
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8.2.2-alpine").withExposedPorts(6379);

    static {
        POSTGRES.start();
        KAFKA.start();
        REDIS.start();
        createRolesAndDatabase();
    }

    private static String randomPassword() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static void createRolesAndDatabase() {
        try {
            Container.ExecResult result = POSTGRES.execInContainer("psql", "-X", "-v", "ON_ERROR_STOP=1",
                    "-U", POSTGRES.getUsername(), "-d", "postgres",
                    "-v", "admin_password=" + DB_ADMIN_PASSWORD,
                    "-v", "report_password=" + DB_REPORT_PASSWORD,
                    "-v", "api_password=" + randomPassword(),
                    "-v", "ingest_password=" + DB_INGEST_PASSWORD,
                    "-v", "worker_password=" + randomPassword(),
                    "-v", "keycloak_password=" + randomPassword(),
                    "-f", "/qopt-sql/01_roles.sql");
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("01_roles.sql failed: " + result.getStderr());
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** JDBC URL of the platform database {@code qopt} created by {@code 01_roles.sql}. */
    public static String platformJdbcUrl() {
        return POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/qopt$1");
    }

    public static String kafkaBootstrapServers() {
        return KAFKA.getBootstrapServers();
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", AbstractIngestIT::platformJdbcUrl);
        registry.add("spring.datasource.username", () -> DB_INGEST_USER);
        registry.add("spring.datasource.password", () -> DB_INGEST_PASSWORD);
        registry.add("spring.flyway.url", AbstractIngestIT::platformJdbcUrl);
        registry.add("spring.flyway.user", () -> DB_ADMIN_USER);
        registry.add("spring.flyway.password", () -> DB_ADMIN_PASSWORD);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    /**
     * Connection as {@code app_admin}, the owner of all objects: cleanup between tests, fixtures that the service
     * itself never writes (projects) and fixtures that change structure. The service never uses it.
     */
    protected static final JdbcTemplate adminJdbc = new JdbcTemplate(new SimpleDriverDataSource(
            new org.postgresql.Driver(), platformJdbcUrl(), DB_ADMIN_USER, DB_ADMIN_PASSWORD));

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @LocalServerPort
    protected int port;

    @LocalManagementPort
    protected int managementPort;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected org.springframework.data.redis.connection.RedisConnectionFactory redis;

    @BeforeEach
    void emptyTablesAndCache() {
        adminJdbc.execute("TRUNCATE statement_event, ingest_batch, project RESTART IDENTITY CASCADE");
        try (var connection = redis.getConnection()) {
            connection.serverCommands().flushAll();
        }
    }

    protected int count(String table) {
        return adminJdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    /**
     * Creates a project with the given access key, as the API service does (only the SHA-256 digest is stored), and
     * returns its id.
     */
    protected long createProject(String name, String key) {
        return adminJdbc.queryForObject("""
                INSERT INTO project (name, token_sha256, token_hint) VALUES (?, sha256(convert_to(?, 'UTF8')), ?)
                RETURNING id""", Long.class, name, key, key.substring(key.length() - 4));
    }

    /** Replaces the key of a project in the database, as the API service does before it publishes the event. */
    protected void replaceKey(long projectId, String newKey) {
        adminJdbc.update("""
                UPDATE project SET token_sha256 = sha256(convert_to(?, 'UTF8')), token_hint = ?,
                       token_created_at = now(), updated_at = now() WHERE id = ?""",
                newKey, newKey.substring(newKey.length() - 4), projectId);
    }

    /** A random well-formed key: 32 bytes in base64url without padding. */
    protected static String newKey() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** {@code POST /api/v1/ingest/batches} over HTTP; {@code key} may be null (no header). */
    protected HttpResponse<String> ingest(String key, String body) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + Protocol.INGEST_PATH))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (key != null) {
            request.header("Authorization", "Bearer " + key);
        }
        return send(request.build());
    }

    /** {@code POST} of a mapping report (ADR 0064) with an optional key. */
    protected HttpResponse<String> postMapping(String key, String body) {
        return post(Protocol.MAPPING_PATH, key, body);
    }

    protected HttpResponse<String> post(String path, String key, String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + key)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return send(request);
    }

    /** {@code GET} on the management port. */
    protected HttpResponse<String> management(String path) {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + managementPort + path))
                .timeout(Duration.ofSeconds(30)).GET().build());
    }

    protected HttpResponse<String> get(String path) {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(30)).GET().build());
    }

    private static HttpResponse<String> send(HttpRequest request) {
        try {
            return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
