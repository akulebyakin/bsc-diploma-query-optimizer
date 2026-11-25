package io.github.akulebyakin.qopt.migrate.reference;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The reference scripts {@code 03_functions_triggers.sql}, {@code 04_views.sql} and {@code 05_grants.sql} hold the
 * statements of the migrations that created their objects (GitHub issue #48). A migration is split into its body
 * (everything before its first {@code GRANT} or {@code REVOKE} line) and its grants (the rest, which must contain
 * only {@code GRANT} and {@code REVOKE} statements). A change to one file without the other fails here.
 */
class LogicScriptsTest {

    static final Path DOCS = Path.of("..", "docs", "database", "sql");
    static final Path MIGRATIONS = Path.of("src", "main", "resources", "db", "migration");

    /** Body and grants of one migration, as statement lines of {@link ReferenceDataScriptTest#statements}. */
    record Parts(List<String> body, List<String> grants) {
    }

    static Parts parts(String migration) throws IOException {
        List<String> lines = ReferenceDataScriptTest.statements(MIGRATIONS.resolve(migration));
        int first = 0;
        while (first < lines.size() && !lines.get(first).matches("^(GRANT|REVOKE) .*")) {
            first++;
        }
        List<String> grants = lines.subList(first, lines.size());
        if (!grants.isEmpty()) {
            assertThat(String.join(" ", grants).split(";")).as(migration + ": statements after the first grant")
                    .allSatisfy(statement -> assertThat(statement.strip()).matches("^(GRANT|REVOKE) .*"));
        }
        return new Parts(lines.subList(0, first), grants);
    }

    static List<String> docs(String script) throws IOException {
        return ReferenceDataScriptTest.statements(DOCS.resolve(script));
    }

    @SafeVarargs
    static List<String> concat(List<String>... parts) {
        List<String> all = new ArrayList<>();
        for (List<String> part : parts) {
            all.addAll(part);
        }
        return all;
    }

    /** 03 = the functions and triggers of V10, then the refresh function of V15; neither file grants anything. */
    @Test
    void functionsScriptHoldsTheBodiesOfV10AndV15() throws IOException {
        List<String> documented = docs("03_functions_triggers.sql");
        assertThat(documented).isNotEmpty().noneMatch(l -> l.matches("^(GRANT|REVOKE) .*"));
        assertThat(documented).isEqualTo(concat(parts("V10__functions_and_triggers.sql").body(),
                parts("V15__refresh_function.sql").body()));
    }

    @Test
    void viewsScriptHoldsTheBodyOfV11() throws IOException {
        List<String> documented = docs("04_views.sql");
        assertThat(documented).isNotEmpty().noneMatch(l -> l.matches("^(GRANT|REVOKE) .*"));
        assertThat(documented).isEqualTo(parts("V11__views_and_masking.sql").body());
    }

    /**
     * 05 = the documented part of V12 (between its reset of the interim rights and Flyway's history table) without its
     * statements on {@code app_write}, which V18 takes back (step B11), then the grants of V14 (service roles), V15
     * (refresh function) and V16 (identity provider subject), in this order.
     */
    @Test
    void grantsScriptHoldsTheGrantsOfV12AndOfTheServiceMigrations() throws IOException {
        List<String> documented = docs("05_grants.sql");
        Parts services = parts("V14__service_grants.sql");
        assertThat(services.body()).as("V14 holds only grants").isEmpty();
        List<String> later = concat(services.grants(), parts("V15__refresh_function.sql").grants(),
                parts("V16__identity_provider_subject.sql").grants());
        assertThat(later).isNotEmpty();
        assertThat(documented.size()).isGreaterThan(later.size());
        int split = documented.size() - later.size();
        assertThat(documented.subList(split, documented.size())).isEqualTo(later);

        List<String> platform = joined(documented.subList(0, split));
        List<String> v12 = joined(ReferenceDataScriptTest.statements(MIGRATIONS.resolve("V12__grants.sql")));
        List<String> v12WithoutAppWrite = v12.stream().filter(statement -> !statement.contains("app_write")).toList();
        assertThat(v12WithoutAppWrite).hasSizeLessThan(v12.size());
        assertThat(Collections.indexOfSubList(v12WithoutAppWrite, platform)).isNotNegative();
        assertThat(documented).noneMatch(line -> line.contains("app_write"));
        // ... because V18 revokes everything V4_1 to V12 gave app_write
        assertThat(joined(ReferenceDataScriptTest.statements(MIGRATIONS.resolve("V18__retire_platform_role.sql"))))
                .anyMatch(st -> st.startsWith("REVOKE ALL ON ALL TABLES IN SCHEMA public FROM app_write;"))
                .anyMatch(st -> st.startsWith("REVOKE ALL ON ALL PROCEDURES IN SCHEMA public FROM app_write;"))
                .anyMatch(st -> st.startsWith("ALTER DEFAULT PRIVILEGES FOR ROLE app_admin IN SCHEMA public"
                        + " REVOKE ALL ON TABLES FROM app_write;"));
    }

    /** Lines grouped into statements: a statement ends with a line whose code before a comment ends in a semicolon. */
    private static List<String> joined(List<String> lines) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : lines) {
            current.append(line).append('\n');
            if (line.replaceFirst("\\s+--.*$", "").endsWith(";")) {
                statements.add(current.toString());
                current.setLength(0);
            }
        }
        if (!current.isEmpty()) {
            statements.add(current.toString());
        }
        return statements;
    }
}
