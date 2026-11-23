package io.github.akulebyakin.qopt.platform.reference;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The Flyway migration {@code R__reference_data.sql} and the reference script
 * {@code docs/database/sql/10_reference_data.sql} hold the same statements. The migration leaves out only the psql
 * commands and the explicit transaction of the script, which Flyway does not need.
 */
class ReferenceDataScriptTest {

    static final Path DOCS_SCRIPT = Path.of("..", "docs", "database", "sql", "10_reference_data.sql");
    static final Path MIGRATION = Path.of("src", "main", "resources", "db", "migration", "R__reference_data.sql");

    @Test
    void migrationHasTheSameStatementsAsTheDocumentedScript() throws IOException {
        assertThat(statements(MIGRATION)).isNotEmpty().isEqualTo(statements(DOCS_SCRIPT));
    }

    /** Lines without comments, psql commands, {@code SET search_path}, {@code BEGIN} / {@code COMMIT} and blanks. */
    static List<String> statements(Path file) throws IOException {
        return Files.readAllLines(file).stream()
                .map(String::strip)
                .filter(l -> !l.isEmpty() && !l.startsWith("--") && !l.startsWith("\\"))
                .filter(l -> !l.equals("SET search_path = public;") && !l.equals("BEGIN;") && !l.equals("COMMIT;"))
                .toList();
    }
}
