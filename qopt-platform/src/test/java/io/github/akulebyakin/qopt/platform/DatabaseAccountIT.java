package io.github.akulebyakin.qopt.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The platform never runs as a superuser (docs/database/security.md section 2, GitHub issue #42): the application's
 * own {@link DataSource} is {@code qopt_app} without superuser-like attributes and without DDL rights, and Flyway
 * migrated as {@code app_admin}. Needs Docker.
 */
class DatabaseAccountIT extends AbstractPostgresIT {

    @Autowired
    DataSource dataSource;

    @Test
    void applicationConnectsAsQoptApp() {
        assertThat(jdbc.queryForObject("SELECT current_user", String.class)).isEqualTo("qopt_app");
    }

    @Test
    void applicationAccountHasNoSuperuserLikeAttributes() {
        Map<String, Object> role = jdbc.queryForMap(
                "SELECT rolsuper, rolcreaterole, rolcreatedb FROM pg_roles WHERE rolname = current_user");
        assertThat(role).containsEntry("rolsuper", false)
                .containsEntry("rolcreaterole", false)
                .containsEntry("rolcreatedb", false);
    }

    @Test
    void applicationAccountCannotCreateTables() throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            assertThatThrownBy(() -> s.execute("CREATE TABLE x (id int)"))
                    .isInstanceOf(SQLException.class)
                    .extracting(e -> ((SQLException) e).getSQLState())
                    .isEqualTo("42501");
        }
    }

    @Test
    void migrationsWereInstalledByAppAdmin() {
        List<String> installers = adminJdbc.queryForList(
                "SELECT DISTINCT installed_by FROM flyway_schema_history", String.class);
        assertThat(installers).containsExactly("app_admin");
    }

    @Test
    void schemaObjectsBelongToAppAdmin() {
        List<String> owners = adminJdbc.queryForList("""
                SELECT DISTINCT tableowner FROM pg_tables WHERE schemaname = 'public'""", String.class);
        assertThat(owners).containsExactly("app_admin");
    }
}
