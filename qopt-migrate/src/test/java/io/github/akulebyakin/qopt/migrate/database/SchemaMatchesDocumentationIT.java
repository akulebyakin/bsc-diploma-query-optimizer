package io.github.akulebyakin.qopt.migrate.database;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.testcontainers.containers.Container;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * The Flyway migrations of the platform produce exactly the structure and rights documented in
 * {@code docs/database/sql} (GitHub issue #51). Container A builds the reference the way {@code run_all.sh} does
 * ({@code 01_roles.sql} as the superuser, then {@code 02}-{@code 05} and {@code 10} as {@code app_admin}); a fresh
 * database in the shared container is migrated by Flyway. Both are compared as normalized
 * {@code pg_dump --schema-only} output and as the privileges of the platform roles. Any difference fails with a
 * readable diff. Needs Docker; no Spring context.
 */
class SchemaMatchesDocumentationIT {

    static final List<String> REFERENCE_SCRIPTS = List.of("02_schema.sql", "03_functions_triggers.sql",
            "04_views.sql", "05_grants.sql", "10_reference_data.sql");

    static PostgreSQLContainer reference;
    static String referenceAdminPassword;

    @BeforeAll
    static void buildReference() throws IOException, InterruptedException {
        reference = new PostgreSQLContainer("postgres:18.0");
        Path sql = Path.of("..", "docs", "database", "sql");
        reference.withCopyFileToContainer(MountableFile.forHostPath(sql.resolve("01_roles.sql")), "/sql/01_roles.sql");
        for (String script : REFERENCE_SCRIPTS) {
            reference.withCopyFileToContainer(MountableFile.forHostPath(sql.resolve(script)), "/sql/" + script);
        }
        reference.start();
        referenceAdminPassword = random();
        run("psql", "-X", "-v", "ON_ERROR_STOP=1", "-U", reference.getUsername(), "-d", "postgres",
                "-v", "admin_password=" + referenceAdminPassword, "-v", "app_password=" + random(),
                "-v", "report_password=" + random(), "-v", "api_password=" + random(),
                "-v", "ingest_password=" + random(), "-v", "worker_password=" + random(),
                "-v", "keycloak_password=" + random(), "-f", "/sql/01_roles.sql");
        for (String script : REFERENCE_SCRIPTS) {
            // the objects are created by app_admin, as in run_all.sh, so ownership and default privileges match
            run("psql", "-X", "-v", "ON_ERROR_STOP=1", "-U", reference.getUsername(), "-d", "qopt",
                    "-c", "SET ROLE app_admin", "-f", "/sql/" + script);
        }
    }

    @AfterAll
    static void stopReference() {
        if (reference != null) {
            reference.stop();
        }
    }

    private static void run(String... command) throws IOException, InterruptedException {
        Container.ExecResult result = reference.execInContainer(command);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException(String.join(" ", command[command.length - 1]) + ": " + result.getStderr());
        }
    }

    private static String random() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String migratedDatabase() {
        String url = AbstractMigratedDatabaseIT.createPlatformDatabase("qopt_schema_check");
        Flyway.configure()
                .dataSource(url, AbstractMigratedDatabaseIT.DB_ADMIN_USER, AbstractMigratedDatabaseIT.DB_ADMIN_PASSWORD)
                .locations("classpath:db/migration").load().migrate();
        return url;
    }

    @Test
    void migrationsProduceTheDocumentedSchemaAndRights() throws Exception {
        String migratedUrl = migratedDatabase();
        Container.ExecResult dump = reference.execInContainer("pg_dump", "--schema-only", "--no-owner",
                "--no-privileges", "-U", reference.getUsername(), "-d", "qopt");
        assertThat(dump.getExitCode()).as(dump.getStderr()).isZero();

        Map<String, String> documented = SchemaComparison.statements(dump.getStdout());
        Map<String, String> migrated = SchemaComparison.statements(
                AbstractMigratedDatabaseIT.schemaDump("qopt_schema_check"));
        assertThat(documented).as("reference schema").hasSizeGreaterThan(200);
        assertThat(SchemaComparison.diff(documented, migrated))
                .as("schema difference between docs/database/sql (-) and the Flyway migrations (+)").isEmpty();

        JdbcTemplate referenceOwner = new JdbcTemplate(new SimpleDriverDataSource(new org.postgresql.Driver(),
                reference.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/qopt$1"), "app_admin",
                referenceAdminPassword));
        JdbcTemplate migratedOwner = AbstractMigratedDatabaseIT.adminJdbcFor(migratedUrl);
        TreeSet<String> documentedRights = SchemaComparison.privileges(referenceOwner);
        TreeSet<String> migratedRights = SchemaComparison.privileges(migratedOwner);
        assertThat(documentedRights).hasSizeGreaterThan(100);
        TreeSet<String> onlyDocumented = new TreeSet<>(documentedRights);
        onlyDocumented.removeAll(migratedRights);
        TreeSet<String> onlyMigrated = new TreeSet<>(migratedRights);
        onlyMigrated.removeAll(documentedRights);
        assertThat(onlyDocumented).as("rights only in docs/database/sql").isEmpty();
        assertThat(onlyMigrated).as("rights only in the migrations").isEmpty();
    }
}
