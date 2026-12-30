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
     * (ADR 0066), the functions of V34 (ADR 0076) and of V53 (ADR 0112), and the audit trigger of V47, which also
     * redefines the procedure {@code complete_analysis_run} (ADR 0099); {@code rebuild_endpoint_hourly} is the one of
     * V54 (ADR 0113);
     * {@code trg_audit_row} is the one of V49 (ADR 0103); 03 grants nothing.
     */
    @Test
    void functionsScriptHoldsTheBodiesOfV10AndV15AndTheLaterFunctionsAndTriggers() throws IOException {
        List<String> documented = docs("03_functions_triggers.sql");
        assertThat(documented).isNotEmpty().noneMatch(l -> l.matches("^(GRANT|REVOKE) .*"));
        List<String> wontFix = parts("V47__wont_fix.sql").body();
        assertThat(documented).isEqualTo(concat(
                withAuditOfV49(withProcedure(parts("V10__functions_and_triggers.sql").body(), wontFix)),
                parts("V15__refresh_function.sql").body(),
                statement(parts("V30__batch_write_recommendation.sql").body(),
                        "CREATE TRIGGER batch_write_recommendation_kind BEFORE INSERT OR UPDATE ON"
                                + " batch_write_recommendation"),
                withFunction(functions(parts("V34__request_times.sql").body()),
                        parts("V54__run_outcomes.sql").body(), "rebuild_endpoint_hourly(p_project_id bigint)"),
                queryTotals(parts("V53__query_hourly.sql").body()),
                statement(wontFix, "CREATE TRIGGER problem_wont_fix_audit AFTER UPDATE ON problem")));
    }

    /** The body with its procedure replaced by the one of a later migration. */
    private static List<String> withProcedure(List<String> body, List<String> later) {
        List<String> latest = new ArrayList<>(procedure(later, "CREATE OR REPLACE PROCEDURE "));
        latest.set(0, latest.getFirst().replace("CREATE OR REPLACE", "CREATE"));
        List<String> old = procedure(body, "CREATE PROCEDURE ");
        int start = Collections.indexOfSubList(body, old);
        return concat(body.subList(0, start), latest, body.subList(start + old.size(), body.size()));
    }

    /** The body with the audit function replaced by the one of V49. */
    private static List<String> withAuditOfV49(List<String> body) throws IOException {
        List<String> latest = new ArrayList<>(procedure(parts("V49__verification_progress.sql").body(),
                "CREATE OR REPLACE FUNCTION trg_audit_row()"));
        latest.set(0, latest.getFirst().replace("CREATE OR REPLACE", "CREATE"));
        List<String> old = procedure(body, "CREATE FUNCTION trg_audit_row()");
        int start = Collections.indexOfSubList(body, old);
        return concat(body.subList(0, start), latest, body.subList(start + old.size(), body.size()));
    }

    /** The body with a SQL function replaced by the one of a later migration. */
    private static List<String> withFunction(List<String> body, List<String> later, String signature) {
        List<String> latest = new ArrayList<>(function(later, "CREATE OR REPLACE FUNCTION " + signature));
        latest.set(0, latest.getFirst().replace("CREATE OR REPLACE", "CREATE"));
        List<String> old = function(body, "CREATE FUNCTION " + signature);
        int start = Collections.indexOfSubList(body, old);
        return concat(body.subList(0, start), latest, body.subList(start + old.size(), body.size()));
    }

    private static List<String> function(List<String> lines, String prefix) {
        int start = 0;
        while (!lines.get(start).startsWith(prefix)) {
            start++;
        }
        return lines.subList(start, start + lines.subList(start, lines.size()).indexOf("$$;") + 1);
    }

    private static List<String> procedure(List<String> lines, String prefix) {
        int start = 0;
        while (!lines.get(start).startsWith(prefix)) {
            start++;
        }
        int end = start;
        while (!lines.get(end).equals("END $$;")) {
            end++;
        }
        return lines.subList(start, end + 1);
    }

    /**
     * 04 = the body of V11, with three views replaced by their later redefinitions: {@code v_recommendation_overview}
     * of V20 (ADR 0034), {@code v_verification_summary} of V32 (ADR 0074), {@code v_problem_list} of V44
     * (ADR 0098). The migrations write {@code CREATE OR REPLACE VIEW}, 04 creates them.
     */
    @Test
    void viewsScriptHoldsTheBodyOfV11WithTheViewsOfV20V32AndV44() throws IOException {
        List<String> documented = docs("04_views.sql");
        assertThat(documented).isNotEmpty().noneMatch(l -> l.matches("^(GRANT|REVOKE) .*"));
        List<String> expected = parts("V11__views_and_masking.sql").body();
        expected = redefined(expected, "V20__one_index_recommendation_per_ddl.sql", "v_recommendation_overview");
        expected = redefined(expected, "V44__service_of_a_finding.sql", "v_problem_list");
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

    /** The function of V53 with its comment, up to the call that fills the totals. */
    private static List<String> queryTotals(List<String> body) {
        return body.subList(body.indexOf("CREATE FUNCTION rebuild_query_hourly(p_project_id bigint) RETURNS void"),
                body.indexOf("SELECT rebuild_query_hourly(id) FROM project;"));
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
     * ADR 0091), V42 (pull requests, ADR 0092), V43 (versions, ADR 0093), V47 (won't fix, ADR 0099), V48
     * (GitHub App, ADR 0102), V49 (verification progress, ADR 0103), V52 (fixed problems), V53 (totals per query,
     * ADR 0112) and V54 (outcomes and Kafka lag, ADR 0113), in this order.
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
                parts("V43__application_versions.sql").grants(),
                parts("V47__wont_fix.sql").grants(),
                parts("V48__github_app.sql").grants(),
                parts("V49__verification_progress.sql").grants(),
                parts("V52__fixed_problems.sql").grants(),
                parts("V53__query_hourly.sql").grants(),
                parts("V54__run_outcomes.sql").grants());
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
