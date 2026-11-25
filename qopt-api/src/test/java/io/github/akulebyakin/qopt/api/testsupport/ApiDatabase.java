package io.github.akulebyakin.qopt.api.testsupport;

import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;

import io.github.akulebyakin.qopt.migrate.MigrateApplication;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.testcontainers.containers.Container;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Platform database for the integration tests of {@code qopt-api}, set up as in production
 * (docs/database/security.md): the container superuser runs {@code docs/database/sql/01_roles.sql}, the migration job
 * of {@code qopt-migrate} migrates as {@code app_admin} and loads the synthetic test data
 * ({@code db/testdata/R__test_data.sql}, docs/database/test-data.md), and the service connects as its runtime role.
 * One PostgreSQL 18.0 container per test JVM.
 */
public final class ApiDatabase {

    public static final String ADMIN_USER = "app_admin";
    /** Runtime role of the service: {@code qopt_api}, member of {@code svc_api} (migration V14). */
    public static final String API_USER = "qopt_api";
    // random per test JVM, like the values from .env in production
    public static final String ADMIN_PASSWORD = randomHex(16);
    public static final String API_PASSWORD = randomHex(16);

    /** Platform account of the experiment script client (role DEVELOPER), not linked to a Keycloak user yet. */
    public static final String SCRIPTS_ACCOUNT_EMAIL = "scripts@example.org";

    static final Path ROLES_SCRIPT = Path.of("..", "docs", "database", "sql", "01_roles.sql");

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.0")
            .withCopyFileToContainer(MountableFile.forHostPath(ROLES_SCRIPT), "/qopt-sql/01_roles.sql");

    static {
        POSTGRES.start();
        createRolesAndDatabase();
        int exitCode = MigrateApplication.run(
                "--spring.datasource.url=" + jdbcUrl(),
                "--spring.datasource.username=" + ADMIN_USER,
                "--spring.datasource.password=" + ADMIN_PASSWORD,
                "--spring.flyway.locations=classpath:db/migration,classpath:db/testdata");
        if (exitCode != 0) {
            throw new IllegalStateException("migration job ended with exit code " + exitCode);
        }
        JdbcTemplate admin = adminJdbc();
        admin.update("INSERT INTO user_account (email, full_name) VALUES (?, 'Experiment Scripts')",
                SCRIPTS_ACCOUNT_EMAIL);
        admin.update("INSERT INTO user_role (user_id, role_code) SELECT id, 'DEVELOPER' FROM user_account "
                + "WHERE email = ?", SCRIPTS_ACCOUNT_EMAIL);
    }

    private ApiDatabase() {
    }

    /** JDBC URL of the platform database {@code qopt}. */
    public static String jdbcUrl() {
        return POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/qopt$1");
    }

    /** Connection as {@code app_admin}, the owner of all objects (fixtures and checks only). */
    public static JdbcTemplate adminJdbc() {
        return new JdbcTemplate(new SimpleDriverDataSource(new org.postgresql.Driver(), jdbcUrl(), ADMIN_USER,
                ADMIN_PASSWORD));
    }

    private static void createRolesAndDatabase() {
        try {
            // passwords of the login roles created by the script
            Container.ExecResult result = POSTGRES.execInContainer("psql", "-X", "-v", "ON_ERROR_STOP=1",
                    "-U", POSTGRES.getUsername(), "-d", "postgres",
                    "-v", "admin_password=" + ADMIN_PASSWORD,
                    "-v", "app_password=" + randomHex(16),
                    "-v", "report_password=" + randomHex(16),
                    "-v", "api_password=" + API_PASSWORD,
                    "-v", "ingest_password=" + randomHex(16),
                    "-v", "worker_password=" + randomHex(16),
                    "-v", "keycloak_password=" + randomHex(16),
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

    private static String randomHex(int bytes) {
        byte[] value = new byte[bytes];
        new SecureRandom().nextBytes(value);
        return HexFormat.of().formatHex(value);
    }
}
