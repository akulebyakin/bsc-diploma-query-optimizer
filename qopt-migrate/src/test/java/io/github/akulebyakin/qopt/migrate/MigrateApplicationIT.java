package io.github.akulebyakin.qopt.migrate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** The migration job as it runs in a container: migrate, report the exit code, stop. Needs Docker. */
class MigrateApplicationIT extends AbstractMigratedDatabaseIT {

    private static String[] arguments(String url, String password, String... more) {
        String[] base = {
                "--spring.datasource.url=" + url,
                "--spring.datasource.username=" + DB_ADMIN_USER,
                "--spring.datasource.password=" + password};
        String[] all = new String[base.length + more.length];
        System.arraycopy(base, 0, all, 0, base.length);
        System.arraycopy(more, 0, all, base.length, more.length);
        return all;
    }

    @Test
    void emptyDatabaseIsMigratedAndTheJobEndsWithExitCodeZero() {
        String url = createPlatformDatabase("qopt_job_empty");
        assertThat(MigrateApplication.run(arguments(url, DB_ADMIN_PASSWORD))).isZero();
        JdbcTemplate db = adminJdbcFor(url);
        assertThat(db.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE NOT success", Integer.class))
                .isZero();
        assertThat(db.queryForObject("SELECT max(version) FROM flyway_schema_history WHERE version IS NOT NULL",
                String.class)).isEqualTo(adminJdbc.queryForObject(
                "SELECT max(version) FROM flyway_schema_history WHERE version IS NOT NULL", String.class));
        // the demo test data are not part of a normal run
        assertThat(db.queryForObject("SELECT count(*) FROM project", Integer.class)).isZero();
    }

    @Test
    void secondRunFindsNothingToDo() {
        String url = createPlatformDatabase("qopt_job_twice");
        assertThat(MigrateApplication.run(arguments(url, DB_ADMIN_PASSWORD))).isZero();
        int applied = adminJdbcFor(url).queryForObject("SELECT count(*) FROM flyway_schema_history", Integer.class);
        assertThat(MigrateApplication.run(arguments(url, DB_ADMIN_PASSWORD))).isZero();
        assertThat(adminJdbcFor(url).queryForObject("SELECT count(*) FROM flyway_schema_history", Integer.class))
                .isEqualTo(applied);
    }

    @Test
    void demoProfileFromTheJobConfigurationAlsoLoadsTheTestData() {
        String url = createPlatformDatabase("qopt_job_demo");
        assertThat(MigrateApplication.run(arguments(url, DB_ADMIN_PASSWORD, "--spring.profiles.active=demo")))
                .isZero();
        assertThat(adminJdbcFor(url).queryForObject("SELECT count(*) FROM project", Integer.class)).isPositive();
    }

    @Test
    void wrongPasswordFailsTheJob() {
        String url = createPlatformDatabase("qopt_job_denied");
        assertThatThrownBy(() -> MigrateApplication.run(arguments(url, "not-the-password")))
                .hasStackTraceContaining("password authentication failed");
    }
}
