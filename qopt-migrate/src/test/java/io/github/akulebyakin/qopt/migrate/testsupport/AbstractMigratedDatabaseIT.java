package io.github.akulebyakin.qopt.migrate.testsupport;

import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;

import io.github.akulebyakin.qopt.migrate.MigrateApplication;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.testcontainers.containers.Container;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Platform database on a real PostgreSQL 18.0 (Testcontainers), set up as in production (docs/database/security.md):
 * the container superuser runs {@code docs/database/sql/01_roles.sql} once, the migration job
 * ({@link MigrateApplication}) migrates as {@code app_admin}, and tests act as the service that does the same thing in
 * production ({@link #apiJdbc}, {@link #ingestJdbc}, {@link #workerJdbc}) or as the owner ({@link #adminJdbc}) where
 * they check a rule that holds for every role. One container is shared by all integration tests of the JVM; tables
 * are emptied before each test. No application context of a service is started: these tests check the migrations
 * only.
 */
public abstract class AbstractMigratedDatabaseIT {

    public static final String DB_ADMIN_USER = "app_admin";
    public static final String DB_REPORT_USER = "qopt_report";
    /** Login roles of the three services (ADR 0017), members of svc_api, svc_ingest and svc_worker. */
    public static final String DB_API_USER = "qopt_api";
    public static final String DB_INGEST_USER = "qopt_ingest";
    public static final String DB_WORKER_USER = "qopt_worker";
    // passwords of the platform roles: random per test JVM, like the values from .env in production
    public static final String DB_ADMIN_PASSWORD = randomHex(16);
    public static final String DB_REPORT_PASSWORD = randomHex(16);
    public static final String DB_API_PASSWORD = randomHex(16);
    public static final String DB_INGEST_PASSWORD = randomHex(16);
    public static final String DB_WORKER_PASSWORD = randomHex(16);
    /** Owner of the separate database keycloak (ADR 0019); the tests only check that it exists. */
    public static final String DB_KEYCLOAK_PASSWORD = randomHex(16);
    /** Login of postgres_exporter (ADR 0023), member of pg_monitor; created because the password is passed. */
    public static final String DB_MONITOR_USER = "qopt_monitor";
    public static final String DB_MONITOR_PASSWORD = randomHex(16);

    /** Active administrator created before the tests, as a service would create it at start-up. */
    public static final String ADMIN_EMAIL = "it-admin@example.org";
    /** The single reference script that creates roles and database, also used by docker-compose.yml. */
    static final Path ROLES_SCRIPT = Path.of("..", "docs", "database", "sql", "01_roles.sql");

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.0")
            .withCopyFileToContainer(MountableFile.forHostPath(ROLES_SCRIPT), "/qopt-sql/01_roles.sql");

    static {
        POSTGRES.start();
        createRolesAndDatabase();
        int exitCode = MigrateApplication.run(
                "--spring.datasource.url=" + platformJdbcUrl(),
                "--spring.datasource.username=" + DB_ADMIN_USER,
                "--spring.datasource.password=" + DB_ADMIN_PASSWORD);
        if (exitCode != 0) {
            throw new IllegalStateException("migration job ended with exit code " + exitCode);
        }
    }

    /**
     * Connection as {@code app_admin}, the owner of all objects: cleanup between tests ({@code TRUNCATE}) and test
     * fixtures that change structure.
     */
    protected static final JdbcTemplate adminJdbc = adminJdbcFor(platformJdbcUrl());

    /** Connection as the login role of qopt-api ({@code qopt_api}, member of {@code svc_api}). */
    protected static final JdbcTemplate apiJdbc = serviceJdbc(DB_API_USER, DB_API_PASSWORD);
    /** Connection as the login role of qopt-ingest ({@code qopt_ingest}, member of {@code svc_ingest}). */
    protected static final JdbcTemplate ingestJdbc = serviceJdbc(DB_INGEST_USER, DB_INGEST_PASSWORD);
    /** Connection as the login role of qopt-worker ({@code qopt_worker}, member of {@code svc_worker}). */
    protected static final JdbcTemplate workerJdbc = serviceJdbc(DB_WORKER_USER, DB_WORKER_PASSWORD);

    static {
        // as qopt-api creates the first administrator at start-up: without a password (sign-in is at Keycloak)
        apiJdbc.update("INSERT INTO user_account (email, full_name) VALUES (?, ?)", ADMIN_EMAIL,
                "Integration Test Administrator");
        apiJdbc.update("INSERT INTO user_role (user_id, role_code) SELECT id, 'ADMINISTRATOR' FROM user_account"
                + " WHERE email = ?", ADMIN_EMAIL);
    }

    private static JdbcTemplate serviceJdbc(String user, String password) {
        return new JdbcTemplate(new SimpleDriverDataSource(new org.postgresql.Driver(), platformJdbcUrl(), user,
                password));
    }

    private static String randomHex(int bytes) {
        byte[] value = new byte[bytes];
        new SecureRandom().nextBytes(value);
        return HexFormat.of().formatHex(value);
    }

    private static void createRolesAndDatabase() {
        try {
            Container.ExecResult result = POSTGRES.execInContainer("psql", "-X", "-v", "ON_ERROR_STOP=1",
                    "-U", POSTGRES.getUsername(), "-d", "postgres",
                    "-v", "admin_password=" + DB_ADMIN_PASSWORD,
                    "-v", "report_password=" + DB_REPORT_PASSWORD,
                    "-v", "api_password=" + DB_API_PASSWORD,
                    "-v", "ingest_password=" + DB_INGEST_PASSWORD,
                    "-v", "worker_password=" + DB_WORKER_PASSWORD,
                    "-v", "keycloak_password=" + DB_KEYCLOAK_PASSWORD,
                    "-v", "monitor_password=" + DB_MONITOR_PASSWORD,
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

    @BeforeEach
    void emptyTables() {
        // as the owner: no service has the TRUNCATE right
        adminJdbc.execute("TRUNCATE statement_event, ingest_batch, project RESTART IDENTITY CASCADE");
        // users created by a test; the administrator created above stays
        adminJdbc.update("DELETE FROM user_account WHERE lower(email) <> lower(?)", ADMIN_EMAIL);
    }

    protected static int count(String table) {
        return adminJdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    /**
     * Inserts a project as {@code qopt_api}, the way the API registers one (only the SHA-256 digest of the random key
     * and its last four characters are stored), and returns the plain key.
     */
    protected static String insertProject(String name) {
        String key = randomHex(32);
        apiJdbc.update("""
                INSERT INTO project (name, token_sha256, token_hint, created_by_user_id)
                SELECT ?, sha256(convert_to(?, 'UTF8')), ?, id FROM user_account WHERE email = ?""",
                name, key, key.substring(key.length() - 4), ADMIN_EMAIL);
        return key;
    }
}
