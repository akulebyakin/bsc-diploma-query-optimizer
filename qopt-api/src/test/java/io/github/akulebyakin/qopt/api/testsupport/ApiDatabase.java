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
    /** Runtime role of qopt-worker, for tests that write with worker code ({@code WorkerWrittenNPlusOneIT}). */
    public static final String WORKER_USER = "qopt_worker";
    static final String WORKER_PASSWORD = randomHex(16);

    /** Platform account of the experiment script client (role DEVELOPER), not linked to a Keycloak user yet. */
    public static final String SCRIPTS_ACCOUNT_EMAIL = "scripts@example.org";

    /** Start of the e-mail of accounts that are members of no project unless a test adds them. */
    static final String OUTSIDER = "outsider-";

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
        everybodyIsAMemberExceptOutsiders(admin);
        admin.update("INSERT INTO user_role (user_id, role_code) SELECT id, 'DEVELOPER' FROM user_account "
                + "WHERE email = ?", SCRIPTS_ACCOUNT_EMAIL);
    }

    private ApiDatabase() {
    }

    /**
     * Membership (ADR 0073) is not the subject of most tests, so triggers of the test database make every account a
     * member of every project, whichever is created first. Accounts whose e-mail starts with {@link #OUTSIDER} are left
     * out: they see what a real account sees ({@code ProjectAccessIT}).
     */
    private static void everybodyIsAMemberExceptOutsiders(JdbcTemplate admin) {
        admin.execute("""
                CREATE FUNCTION test_everybody_is_a_member() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER
                    SET search_path = public AS $$
                BEGIN
                    INSERT INTO project_member (project_id, user_id)
                    SELECT p.id, u.id FROM project p CROSS JOIN user_account u
                     WHERE u.email NOT LIKE '%1$s%%'
                       AND CASE TG_TABLE_NAME WHEN 'project' THEN p.id ELSE u.id END = NEW.id
                    ON CONFLICT DO NOTHING;
                    RETURN NULL;
                END $$;
                CREATE TRIGGER test_everybody_is_a_member AFTER INSERT ON project
                    FOR EACH ROW EXECUTE FUNCTION test_everybody_is_a_member();
                CREATE TRIGGER test_everybody_is_a_member AFTER INSERT ON user_account
                    FOR EACH ROW EXECUTE FUNCTION test_everybody_is_a_member();
                INSERT INTO project_member (project_id, user_id)
                SELECT p.id, u.id FROM project p CROSS JOIN user_account u ON CONFLICT DO NOTHING;
                """.formatted(OUTSIDER));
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

    /** Connection as {@code qopt_worker} (member of {@code svc_worker}), with the rights of qopt-worker. */
    public static javax.sql.DataSource workerDataSource() {
        return new SimpleDriverDataSource(new org.postgresql.Driver(), jdbcUrl(), WORKER_USER, WORKER_PASSWORD);
    }

    /**
     * Moves every time of the platform database by {@code now() - anchor}, so that the demo data looks to the service
     * as it looked on the anchor day: "last 24 hours" and "last 7 days" select the same rows whatever the date of the
     * test run. Triggers are switched off for the update (session replication role, superuser only), because the
     * history and evidence tables refuse updates. For tests with a database of their own only
     * ({@code ApiExamplesIT}).
     */
    public static void shiftTimesToAnchor(java.time.Instant anchor) {
        JdbcTemplate superuser = new JdbcTemplate(new SimpleDriverDataSource(new org.postgresql.Driver(), jdbcUrl(),
                POSTGRES.getUsername(), POSTGRES.getPassword()));
        superuser.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
            try (var statement = connection.createStatement()) {
                statement.execute("SET session_replication_role = replica");
                statement.execute("""
                        DO $$
                        DECLARE
                            t record;
                            delta interval := now() - timestamptz '%s';
                        BEGIN
                            -- all columns of a table in one UPDATE, so checks such as updated_at >= created_at hold
                            FOR t IN SELECT col.table_name,
                                            string_agg(format('%%I = %%I + $1', col.column_name, col.column_name),
                                                       ', ') AS assignments
                                       FROM information_schema.columns col
                                       JOIN information_schema.tables tab
                                         ON tab.table_schema = col.table_schema AND tab.table_name = col.table_name
                                      WHERE col.table_schema = 'public' AND tab.table_type = 'BASE TABLE'
                                        AND col.data_type = 'timestamp with time zone'
                                        AND col.is_generated = 'NEVER'
                                      GROUP BY col.table_name
                            LOOP
                                EXECUTE format('UPDATE public.%%I SET %%s', t.table_name, t.assignments) USING delta;
                            END LOOP;
                        END $$""".formatted(anchor));
                statement.execute("SET session_replication_role = DEFAULT");
                // moved by less than a whole hour, the hourly totals would no longer start on the hour
                statement.execute("SELECT rebuild_endpoint_hourly(id) FROM project");
                statement.execute("SELECT rebuild_query_hourly(id) FROM project");
            }
            return null;
        });
    }

    private static void createRolesAndDatabase() {
        try {
            // passwords of the login roles created by the script
            Container.ExecResult result = POSTGRES.execInContainer("psql", "-X", "-v", "ON_ERROR_STOP=1",
                    "-U", POSTGRES.getUsername(), "-d", "postgres",
                    "-v", "admin_password=" + ADMIN_PASSWORD,
                    "-v", "report_password=" + randomHex(16),
                    "-v", "api_password=" + API_PASSWORD,
                    "-v", "ingest_password=" + randomHex(16),
                    "-v", "worker_password=" + WORKER_PASSWORD,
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
