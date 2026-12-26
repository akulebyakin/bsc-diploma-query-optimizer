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

    /**
     * 03 = the functions and triggers of V10, then the refresh function of V15, then the detail-type trigger of V30
     * (ADR 0066) and the functions of V34 (ADR 0076); 03 grants nothing.
     */
    @Test
    void functionsScriptHoldsTheBodiesOfV10AndV15AndTheTriggerOfV30AndTheFunctionsOfV34() throws IOException {
        List<String> documented = docs("03_functions_triggers.sql");
        assertThat(documented).isNotEmpty().noneMatch(l -> l.matches("^(GRANT|REVOKE) .*"));
        assertThat(documented).isEqualTo(concat(parts("V10__functions_and_triggers.sql").body(),
                parts("V15__refresh_function.sql").body(),
                statement(parts("V30__batch_write_recommendation.sql").body(),
                        "CREATE TRIGGER batch_write_recommendation_kind BEFORE INSERT OR UPDATE ON"
                                + " batch_write_recommendation"),
                functions(parts("V34__request_times.sql").body())));
    }

    /**
     * 04 = the body of V11, with three views replaced by their later redefinitions: {@code v_recommendation_overview}
     * of V20 (ADR 0034), {@code v_verification_summary} of V32 (ADR 0074), {@code v_problem_list} of V39
     * (ADR 0085). The migrations write {@code CREATE OR REPLACE VIEW}, 04 creates them.
     */
    @Test
    void viewsScriptHoldsTheBodyOfV11WithTheViewsOfV20V32AndV39() throws IOException {
        List<String> documented = docs("04_views.sql");
        assertThat(documented).isNotEmpty().noneMatch(l -> l.matches("^(GRANT|REVOKE) .*"));
        List<String> expected = parts("V11__views_and_masking.sql").body();
        expected = redefined(expected, "V20__one_index_recommendation_per_ddl.sql", "v_recommendation_overview");
        expected = redefined(expected, "V39__one_missing_index_one_cause.sql", "v_problem_list");
        expected = redefined(expected, "V32__unknown_share_and_request_times.sql", "v_verification_summary");
        assertThat(documented).isEqualTo(expected);
    }

    /** The function section of a migration: from its first function to the backfill that follows. */
    private static List<String> functions(List<String> body) {
        int from = 0;
        while (!body.get(from).startsWith("CREATE FUNCTION ")) {
            from++;
        }
        int to = from;
        while (!body.get(to).startsWith("INSERT INTO request_event ")) {
            to++;
        }
        return body.subList(from, to);
    }

    private static List<String> redefined(List<String> views, String migration, String view) throws IOException {
        List<String> latest = new ArrayList<>(
                statement(parts(migration).body(), "CREATE OR REPLACE VIEW " + view + " AS"));
        latest.set(0, "CREATE VIEW " + view + " AS");
        List<String> old = statement(views, "CREATE VIEW " + view + " AS");
        int start = Collections.indexOfSubList(views, old);
        return concat(views.subList(0, start), latest, views.subList(start + old.size(), views.size()));
    }

    /** The lines of the statement that starts with {@code firstLine}, up to the line that ends in a semicolon. */
    private static List<String> statement(List<String> lines, String firstLine) {
        int start = lines.indexOf(firstLine);
        assertThat(start).as("statement " + firstLine).isNotNegative();
        int end = start;
        while (!lines.get(end).endsWith(";")) {
            end++;
        }
        return lines.subList(start, end + 1);
    }

    /**
     * 05 = the documented part of V12 (between its reset of the interim rights and Flyway's history table) without its
     * statements on {@code app_write}, which V18 takes back (step B11), then the grants of V14 (service roles), V15
     * (refresh function), V16 (identity provider subject) and V20 (recommendation links, ADR 0034),
     * V22 (assistant answers), V23 (scenario versions), V24 (problem facts, ADR 0050), V25 (assistant model
     * settings, ADR 0054), V26 (collector contact, ADR 0060), V27 (mapping reports, ADR 0064), V29 (trace measures,
     * ADR 0065), V30 (batch writes, ADR 0066), V31 (agent keys, ADR 0063), V33 (project members, ADR 0073), V34
     * (request times, ADR 0076), V37 (uploaded copies, ADR 0078), V38 (background runs, ADR 0086), V41 (fix plan,
     * ADR 0091), V42 (pull requests, ADR 0092) and V43 (versions, ADR 0093), in this order.
     */
    @Test
    void grantsScriptHoldsTheGrantsOfV12AndOfTheServiceMigrations() throws IOException {
        List<String> documented = docs("05_grants.sql");
        Parts services = parts("V14__service_grants.sql");
        assertThat(services.body()).as("V14 holds only grants").isEmpty();
        List<String> later = concat(services.grants(), parts("V15__refresh_function.sql").grants(),
                parts("V16__identity_provider_subject.sql").grants(),
                parts("V20__one_index_recommendation_per_ddl.sql").grants(),
                parts("V22__assistant_answers.sql").grants(), parts("V23__scenario_versions.sql").grants(),
                parts("V24__problem_facts.sql").grants(), parts("V25__assistant_model_settings.sql").grants(),
                parts("V26__collector_contact.sql").grants(), parts("V27__mapping_report.sql").grants(),
                parts("V29__problem_trace_measure.sql").grants(),
                parts("V30__batch_write_recommendation.sql").grants(),
                parts("V31__agent_keys.sql").grants(), parts("V33__project_members.sql").grants(),
                parts("V34__request_times.sql").grants(),
                parts("V37__uploaded_database_copies.sql").grants(),
                parts("V38__background_runs.sql").grants(),
                parts("V41__fix_plan.sql").grants(),
                parts("V42__pull_requests.sql").grants(),
                parts("V43__application_versions.sql").grants());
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
