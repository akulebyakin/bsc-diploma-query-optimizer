package io.github.akulebyakin.qopt.worker.testsupport;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;

import io.github.akulebyakin.qopt.migrate.MigrateApplication;
import io.github.akulebyakin.qopt.worker.WorkerApplication;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.Container;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * The worker on a real PostgreSQL 18.0 and a real Kafka broker (Testcontainers). Both containers are shared by all
 * integration tests of the JVM, so that cached Spring contexts keep running infrastructure; tables are emptied before
 * each test.
 * <p>
 * The database is set up as in production (docs/database/security.md): the container superuser runs
 * {@code docs/database/sql/01_roles.sql} once, the migration job of {@code qopt-migrate} migrates as {@code app_admin},
 * and the worker connects with its own role {@code qopt_worker} (member of {@code svc_worker}, migration V14). Workload rows are inserted with SQL ({@link WorkloadFixtures}), never through the ingest
 * endpoint, which is another service.
 */
@SpringBootTest(classes = WorkerApplication.class)
@TestPropertySource(properties = "spring.config.name=" + WorkerApplication.CONFIG_NAME + ",application")
public abstract class AbstractWorkerIT {

    public static final String DB_ADMIN_USER = "app_admin";
    public static final String DB_WORKER_USER = "qopt_worker";
    // passwords of the platform roles: random per test JVM, like the values from .env in production
    public static final String DB_ADMIN_PASSWORD = randomHex(16);
    public static final String DB_WORKER_PASSWORD = randomHex(16);
    static final String DB_REPORT_PASSWORD = randomHex(16);

    /** The single reference script that creates roles and database, also used by docker-compose.yml. */
    static final Path ROLES_SCRIPT = Path.of("..", "docs", "database", "sql", "01_roles.sql");

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.0")
            .withCopyFileToContainer(MountableFile.forHostPath(ROLES_SCRIPT), "/qopt-sql/01_roles.sql");

    /** One broker in KRaft mode, as on the VM (ADR 0018). */
    protected static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0");

    static {
        POSTGRES.start();
        KAFKA.start();
        createRolesAndDatabase();
        int exitCode = MigrateApplication.run(
                "--spring.datasource.url=" + platformJdbcUrl(),
                "--spring.datasource.username=" + DB_ADMIN_USER,
                "--spring.datasource.password=" + DB_ADMIN_PASSWORD);
        if (exitCode != 0) {
            throw new IllegalStateException("migration job ended with exit code " + exitCode);
        }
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
                    "-v", "api_password=" + randomHex(16),
                    "-v", "ingest_password=" + randomHex(16),
                    "-v", "worker_password=" + DB_WORKER_PASSWORD,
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

    /** JDBC URL of the platform database {@code qopt} created by {@code 01_roles.sql}. */
    public static String platformJdbcUrl() {
        return jdbcUrlOf("qopt");
    }

    private static String jdbcUrlOf(String database) {
        return POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", AbstractWorkerIT::platformJdbcUrl);
        registry.add("spring.datasource.username", () -> DB_WORKER_USER);
        registry.add("spring.datasource.password", () -> DB_WORKER_PASSWORD);
        // application.properties maps spring.kafka.bootstrap-servers to it; a test can replace the broker address
        registry.add("qopt.test.kafka-bootstrap-servers", KAFKA::getBootstrapServers);
    }

    /**
     * Connection as {@code app_admin}, the owner of all objects: cleanup between tests and the workload fixtures (the
     * worker's own role will not be allowed to write workload tables, ADR 0017). The worker never uses it.
     */
    protected static final JdbcTemplate adminJdbc = new JdbcTemplate(
            new SimpleDriverDataSource(new org.postgresql.Driver(), platformJdbcUrl(), DB_ADMIN_USER, DB_ADMIN_PASSWORD));

    /**
     * Creates a database in the shared container, runs the given classpath scripts in it and returns its JDBC URL.
     * Used as an analysis database (a stand-in for a copy restored from a snapshot) and as the source of dump files.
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
                try (InputStream in = AbstractWorkerIT.class.getResourceAsStream(script)) {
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
    protected static String createPlatformDatabase(String name) {
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()); Statement s = admin.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS " + name);
            s.execute("CREATE DATABASE " + name + " OWNER app_admin ENCODING 'UTF8' TEMPLATE template0");
            s.execute("REVOKE ALL ON DATABASE " + name + " FROM PUBLIC");
            s.execute("GRANT CONNECT ON DATABASE " + name + " TO app_read, svc_api, svc_ingest, svc_worker");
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

    /** Writes a {@code pg_dump -Fc} archive of a database of the shared container (PostgreSQL 18) to a local file. */
    protected static void customFormatDump(String database, Path target) {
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

    /** The worker's own connection ({@code qopt_worker}). */
    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected JsonMapper json;

    protected final WorkloadFixtures fixtures = new WorkloadFixtures(adminJdbc);

    /**
     * The analysis repository on the owner's connection, for the read models of the screens ({@code v_problem_list},
     * {@code v_recommendation_overview}): those views belong to qopt-api (V14 grants them to {@code svc_api}), and the
     * worker's role may not read them. The worker's own reads and writes use its injected repository.
     */
    protected AnalysisRepository readModelAsOwner() {
        return new AnalysisRepository(adminJdbc, new DataSourceTransactionManager(adminJdbc.getDataSource()), json);
    }

    @BeforeEach
    void emptyTables() {
        // as the owner: qopt_worker has no TRUNCATE right. Identities are not restarted: an event left on a topic by an
        // earlier test then names rows that no longer exist and finds nothing to do.
        adminJdbc.execute("TRUNCATE statement_event, ingest_batch, project CASCADE");
    }

    protected int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
