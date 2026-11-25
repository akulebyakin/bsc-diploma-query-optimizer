package io.github.akulebyakin.qopt.migrate.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every negative case of {@code docs/database/sql/90_check_constraints.sql} (GitHub issue #51), read from that file so
 * the two cannot drift apart, run as the owner {@code app_admin} (the rules hold for every role; what each service may
 * do at all is {@link DatabasePrivilegesIT}'s job) on a database migrated by Flyway with
 * the demo test data. Each case runs in its own transaction, which is rolled back, and must fail with the SQLSTATE
 * the script expects. Needs Docker; no Spring context.
 */
class ConstraintsIT {

    static final Path SCRIPT = Path.of("..", "docs", "database", "sql", "90_check_constraints.sql");
    static final Pattern CASE = Pattern.compile(
            "pg_temp\\.expect_error\\('((?:[^']|'')*)',\\s*\\$q\\$(.*?)\\$q\\$,\\s*'([0-9A-Z]{5})'\\);", Pattern.DOTALL);

    static String url;

    @BeforeAll
    static void databaseWithTestData() {
        url = AbstractMigratedDatabaseIT.createPlatformDatabase("qopt_constraints");
        Flyway.configure().dataSource(url, AbstractMigratedDatabaseIT.DB_ADMIN_USER, AbstractMigratedDatabaseIT.DB_ADMIN_PASSWORD)
                .locations("classpath:db/migration", "classpath:db/testdata").load().migrate();
    }

    static List<Arguments> cases() throws IOException {
        List<Arguments> cases = new ArrayList<>();
        Matcher m = CASE.matcher(Files.readString(SCRIPT));
        while (m.find()) {
            cases.add(Arguments.of(m.group(1).replace("''", "'"), m.group(2), m.group(3)));
        }
        return cases;
    }

    @Test
    void scriptHasAllTwentyFourCases() throws IOException {
        assertThat(cases()).hasSize(24);
    }

    @ParameterizedTest(name = "{0} -> {2}")
    @MethodSource("cases")
    void caseIsRejectedWithTheExpectedSqlState(String name, String sql, String sqlState) throws SQLException {
        try (Connection c = DriverManager.getConnection(url, AbstractMigratedDatabaseIT.DB_ADMIN_USER,
                AbstractMigratedDatabaseIT.DB_ADMIN_PASSWORD)) {
            assertThat(c.createStatement().executeQuery("SELECT current_user").next()).isTrue();
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                s.execute(sql);
                fail("case \"%s\" was accepted but must be rejected with %s", name, sqlState);
            } catch (SQLException e) {
                assertThat(e.getSQLState()).as("%s: %s", name, e.getMessage()).isEqualTo(sqlState);
            } finally {
                c.rollback();
            }
        }
    }
}
