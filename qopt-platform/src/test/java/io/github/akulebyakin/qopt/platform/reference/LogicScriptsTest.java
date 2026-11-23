package io.github.akulebyakin.qopt.platform.reference;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * V10, V11 and V12 hold the statements of the reference scripts {@code 03_functions_triggers.sql} and
 * {@code 04_views.sql}, followed only by the grants and revokes the application needs before V12 (GitHub issue
 * #48). A change to one file without the other fails here.
 */
class LogicScriptsTest {

    @ParameterizedTest
    @CsvSource({
            "03_functions_triggers.sql, V10__functions_and_triggers.sql",
            "04_views.sql, V11__views_and_masking.sql"})
    void migrationStartsWithTheDocumentedStatementsAndAddsOnlyGrants(String docs, String migration)
            throws IOException {
        List<String> documented = ReferenceDataScriptTest.statements(Path.of("..", "docs", "database", "sql", docs));
        List<String> migrated = ReferenceDataScriptTest.statements(
                Path.of("src", "main", "resources", "db", "migration", migration));
        assertThat(documented).isNotEmpty();
        assertThat(migrated.subList(0, documented.size())).isEqualTo(documented);
        String added = String.join(" ", migrated.subList(documented.size(), migrated.size()));
        assertThat(added.split(";")).isNotEmpty()
                .allSatisfy(statement -> assertThat(statement.strip()).matches("^(GRANT|REVOKE) .*"));
    }

    /** V12 = reset of the interim rights, then exactly the statements of 05_grants.sql, then Flyway's table. */
    @Test
    void grantsMigrationContainsTheDocumentedGrants() throws IOException {
        List<String> documented = ReferenceDataScriptTest.statements(
                Path.of("..", "docs", "database", "sql", "05_grants.sql"));
        List<String> migrated = ReferenceDataScriptTest.statements(
                Path.of("src", "main", "resources", "db", "migration", "V12__grants.sql"));
        assertThat(documented).isNotEmpty();
        assertThat(java.util.Collections.indexOfSubList(migrated, documented)).isPositive();
    }
}
