package io.github.akulebyakin.qopt.platform.testsupport;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.OptionalLong;

import io.github.akulebyakin.qopt.ingest.batch.IngestRepository;
import io.github.akulebyakin.qopt.platform.project.ProjectTokens;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.Container;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Full platform on a real PostgreSQL 18.0 (Testcontainers). One container is shared by all integration tests
 * of the JVM so that cached Spring contexts keep a running database; tables are emptied before each test.
 * <p>
 * The database is set up exactly as in production (docs/database/security.md): the container superuser runs
 * {@code docs/database/sql/01_roles.sql} once, Flyway migrates as {@code app_admin} and the platform connects as
 * {@code qopt_app}. The superuser is used afterwards only by {@link #createDatabase}, which stands in for a snapshot
 * restore on another server.
 */
@SpringBootTest(properties = {
        "qopt.admin.user=" + AbstractPostgresIT.ADMIN_USER,
        "qopt.admin.password=" + AbstractPostgresIT.ADMIN_PASSWORD,
        "qopt.maintenance.endpoint-stats-refresh-enabled=false"})
@AutoConfigureMockMvc
public abstract class AbstractPostgresIT {

    public static final String ADMIN_USER = "it-admin@example.org";
    // test-only value for throwaway Testcontainers databases, not a real credential
    public static final String ADMIN_PASSWORD = "it-admin-password";

    public static final String DB_ADMIN_USER = "app_admin";
    public static final String DB_APP_USER = "qopt_app";
    public static final String DB_REPORT_USER = "qopt_report";
    /** Login roles of the three services (ADR 0017), members of svc_api, svc_ingest and svc_worker. */
    public static final String DB_API_USER = "qopt_api";
    public static final String DB_INGEST_USER = "qopt_ingest";
    public static final String DB_WORKER_USER = "qopt_worker";
    // passwords of the platform roles: random per test JVM, like the values from .env in production
    public static final String DB_ADMIN_PASSWORD = randomPassword();
    public static final String DB_APP_PASSWORD = randomPassword();
    public static final String DB_REPORT_PASSWORD = randomPassword();
    public static final String DB_API_PASSWORD = randomPassword();
    public static final String DB_INGEST_PASSWORD = randomPassword();
    public static final String DB_WORKER_PASSWORD = randomPassword();
    /** Owner of the separate database keycloak (ADR 0019); the tests only check that it exists. */
    public static final String DB_KEYCLOAK_PASSWORD = randomPassword();

    /** The single reference script that creates roles and database, also used by docker-compose.yml. */
    static final Path ROLES_SCRIPT = Path.of("..", "docs", "database", "sql", "01_roles.sql");

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.0")
            .withCopyFileToContainer(MountableFile.forHostPath(ROLES_SCRIPT), "/qopt-sql/01_roles.sql");

    static {
        POSTGRES.start();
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
                    "-v", "app_password=" + DB_APP_PASSWORD,
                    "-v", "report_password=" + DB_REPORT_PASSWORD,
                    "-v", "api_password=" + DB_API_PASSWORD,
                    "-v", "ingest_password=" + DB_INGEST_PASSWORD,
                    "-v", "worker_password=" + DB_WORKER_PASSWORD,
                    "-v", "keycloak_password=" + DB_KEYCLOAK_PASSWORD,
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
        return jdbcUrlOf("qopt");
    }

    private static String jdbcUrlOf(String database) {
        return POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", AbstractPostgresIT::platformJdbcUrl);
        registry.add("spring.datasource.username", () -> DB_APP_USER);
        registry.add("spring.datasource.password", () -> DB_APP_PASSWORD);
        registry.add("spring.flyway.user", () -> DB_ADMIN_USER);
        registry.add("spring.flyway.password", () -> DB_ADMIN_PASSWORD);
    }

    /**
     * Connection as {@code app_admin}, the owner of all objects: cleanup between tests ({@code TRUNCATE}) and test
     * fixtures that change structure. The platform itself never uses it.
     */
    protected static final JdbcTemplate adminJdbc = new JdbcTemplate(
            new SimpleDriverDataSource(new org.postgresql.Driver(), platformJdbcUrl(), DB_ADMIN_USER, DB_ADMIN_PASSWORD));

    /**
     * Creates a database in the shared container, runs the given classpath scripts in it and returns its JDBC URL.
     * Used as an analysis database (a stand-in for a copy restored from a snapshot).
     */
    protected static String createDatabase(String name, String... classpathScripts) {
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()); Statement s = admin.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS " + name);
            s.execute("CREATE DATABASE " + name);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        String url = jdbcUrlOf(name);
        try (Connection db = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement s = db.createStatement()) {
            for (String script : classpathScripts) {
                try (InputStream in = AbstractPostgresIT.class.getResourceAsStream(script)) {
                    s.execute(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        } catch (SQLException | IOException e) {
            throw new IllegalStateException(e);
        }
        return url;
    }

    /**
     * Creates another empty platform database owned by {@code app_admin}, set up like {@code qopt} by
     * {@code 01_roles.sql}, and returns its JDBC URL. Used by migration tests that start from an older version.
     */
    public static String createPlatformDatabase(String name) {
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()); Statement s = admin.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS " + name);
            s.execute("CREATE DATABASE " + name + " OWNER app_admin ENCODING 'UTF8' TEMPLATE template0");
            s.execute("REVOKE ALL ON DATABASE " + name + " FROM PUBLIC");
            s.execute("GRANT CONNECT ON DATABASE " + name + " TO app_read");
            s.execute("GRANT TEMPORARY ON DATABASE " + name + " TO app_write");
            s.execute("GRANT CONNECT ON DATABASE " + name + " TO svc_api, svc_ingest, svc_worker");
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        String url = jdbcUrlOf(name);
        try (Connection db = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement s = db.createStatement()) {
            s.execute("REVOKE ALL ON SCHEMA public FROM PUBLIC");
            s.execute("GRANT USAGE ON SCHEMA public TO app_read");
            s.execute("ALTER DEFAULT PRIVILEGES FOR ROLE app_admin REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC");
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return url;
    }

    /** Owner connection ({@code app_admin}) to another platform database created by {@link #createPlatformDatabase}. */
    public static JdbcTemplate adminJdbcFor(String url) {
        return new JdbcTemplate(new SimpleDriverDataSource(new org.postgresql.Driver(), url, DB_ADMIN_USER,
                DB_ADMIN_PASSWORD));
    }

    /** {@code pg_dump --schema-only --no-owner --no-privileges} of a database in the shared container. */
    public static String schemaDump(String database) {
        try {
            Container.ExecResult result = POSTGRES.execInContainer("pg_dump", "--schema-only", "--no-owner",
                    "--no-privileges", "-U", POSTGRES.getUsername(), "-d", database);
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("pg_dump failed: " + result.getStderr());
            }
            return result.getStdout();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Writes a {@code pg_dump -Fc} archive of a database of the shared container (PostgreSQL 18) to a local file. */
    public static void customFormatDump(String database, java.nio.file.Path target) {
        try {
            Container.ExecResult result = POSTGRES.execInContainer("pg_dump", "-Fc", "-U", POSTGRES.getUsername(),
                    "-d", database, "-f", "/tmp/qopt-it.dump");
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("pg_dump failed: " + result.getStderr());
            }
            POSTGRES.copyFileFromContainer("/tmp/qopt-it.dump", target.toString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Container superuser; only for databases created by {@link #createDatabase}. */
    protected static String databaseUser() {
        return POSTGRES.getUsername();
    }

    protected static String databasePassword() {
        return POSTGRES.getPassword();
    }

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JsonMapper json;

    @Autowired
    private PlatformTransactionManager transactions;

    @BeforeEach
    void emptyTables() {
        // as the owner: qopt_app has no TRUNCATE right
        adminJdbc.execute("TRUNCATE statement_event, ingest_batch, project RESTART IDENTITY CASCADE");
        // users created by a test; the administrator from QOPT_ADMIN_USER (created at start-up) stays
        adminJdbc.update("DELETE FROM user_account WHERE lower(email) <> lower(?)", ADMIN_USER);
    }

    protected int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    /** Registers a project through the admin REST endpoint and returns its plain token. */
    protected String registerProject(String name) throws Exception {
        String body = mvc.perform(post("/api/v1/projects").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asString();
    }

    /**
     * Stores a batch under the project of the token, as the ingest service does: the token is checked by its digest
     * and the batch is written by qopt-ingest's repository, through SQL as {@code qopt_app}. The ingest endpoint
     * itself moved to qopt-ingest (step B4); its HTTP behaviour is tested there. Returns the batch id.
     *
     * @throws IllegalArgumentException if no project has this token
     */
    protected long ingest(String token, EventBatch batch) {
        long projectId = projectOfToken(token).orElseThrow(
                () -> new IllegalArgumentException("no project has this token"));
        // one transaction per batch, as in the ingest service: stored completely or not at all
        Long batchId = new TransactionTemplate(transactions).execute(
                status -> new IngestRepository(jdbc, json).store(projectId, batch, Instant.now()));
        return batchId;
    }

    protected long ingest(String token, String body) {
        return ingest(token, json.readValue(body, EventBatch.class));
    }

    /** Project id whose stored token digest matches the token (the check of qopt-ingest), or empty. */
    protected OptionalLong projectOfToken(String token) {
        List<Long> ids = jdbc.queryForList("SELECT id FROM project WHERE token_sha256 = ?", Long.class,
                (Object) ProjectTokens.sha256(token));
        return ids.isEmpty() ? OptionalLong.empty() : OptionalLong.of(ids.getFirst());
    }
}
