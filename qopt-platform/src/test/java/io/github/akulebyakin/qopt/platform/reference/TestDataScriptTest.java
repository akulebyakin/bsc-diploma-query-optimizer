package io.github.akulebyakin.qopt.platform.reference;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The demo migration {@code db/testdata/R__test_data.sql} holds the statements of
 * {@code docs/database/sql/20_test_data.sql}, after only its guard against loading the data twice.
 */
class TestDataScriptTest {

    @Test
    void demoMigrationEndsWithTheDocumentedTestData() throws IOException {
        List<String> documented = ReferenceDataScriptTest.statements(
                Path.of("..", "docs", "database", "sql", "20_test_data.sql"));
        List<String> migrated = ReferenceDataScriptTest.statements(
                Path.of("src", "main", "resources", "db", "testdata", "R__test_data.sql"));
        assertThat(documented).hasSizeGreaterThan(100);
        List<String> guard = migrated.subList(0, migrated.size() - documented.size());
        assertThat(migrated.subList(guard.size(), migrated.size())).isEqualTo(documented);
        assertThat(String.join("\n", guard)).startsWith("DO $$").contains("RAISE EXCEPTION").endsWith("END $$;");
    }
}
