package io.github.akulebyakin.qopt.migrate.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

/**
 * Access rights of V12, V14 to V16 and V18 (docs/database/security.md, GitHub issue #49, ADR 0017), checked as the
 * real login roles: the read-only role {@code qopt_report} ({@code sql/91_check_read_role.sql}), the service roles {@code qopt_api}, {@code qopt_ingest} and {@code qopt_worker}
 * ({@code sql/93_check_service_roles.sql}), the monitoring role {@code qopt_monitor}, the superuser rule and default privileges
 * ({@code sql/92_check_admin_and_superuser.sql}), and guards that every table has an explicit access decision for the
 * platform roles and for each service. Needs Docker.
 */
class DatabasePrivilegesIT extends AbstractMigratedDatabaseIT {

    /**
     * How the read role {@code app_read} ({@code qopt_report}) may use a table. Who may write it is decided per
     * service in {@link #SERVICE_DECISIONS}; {@code app_write}, the group of the removed qopt-platform, has no rights
     * since V18.
     */
    enum Access {
        /** app_read reads it: operational data. */
        READ_WRITE,
        /** app_read reads it; no service changes it: reference data, append-only history and audit. */
        READ_ONLY,
        /** Holds personal data or secrets: app_read only through masked views or non-personal columns. */
        PERSONAL,
        /** Evidence of a verification: app_read reads it; inserted by the worker, never updated. */
        EVIDENCE,
        /** Used only by migrations. */
        MIGRATIONS_ONLY
    }

    /**
     * The access decision of the read role for EVERY table of the schema. A migration that adds a table must add it
     * here after following the checklist in security.md section 3; otherwise {@link #everyTableHasAnAccessDecision}
     * fails.
     */
    static final Map<String, Access> DECISIONS = new TreeMap<>(Map.ofEntries(
            Map.entry("role", Access.READ_ONLY),
            Map.entry("problem_type", Access.READ_ONLY),
            Map.entry("problem_status", Access.READ_ONLY),
            Map.entry("recommendation_kind", Access.READ_ONLY),
            Map.entry("recommendation_status", Access.READ_ONLY),
            Map.entry("recommendation_status_transition", Access.READ_ONLY),
            Map.entry("verification_status", Access.READ_ONLY),
            Map.entry("verdict", Access.READ_ONLY),
            Map.entry("user_account", Access.PERSONAL),
            Map.entry("user_role", Access.READ_WRITE),
            Map.entry("project", Access.PERSONAL),
            Map.entry("database_snapshot", Access.READ_WRITE),
            Map.entry("ingest_batch", Access.READ_WRITE),
            // V27, ADR 0064: JPA mapping reports; names and six fixed settings, no personal data
            Map.entry("mapping_report", Access.EVIDENCE),
            // V43, ADR 0093: results of version tests; versions, names, figures and SQL without values
            Map.entry("version_test", Access.EVIDENCE),
            Map.entry("endpoint", Access.READ_WRITE),
            Map.entry("code_location", Access.READ_WRITE),
            Map.entry("query_fingerprint", Access.READ_WRITE),
            Map.entry("statement_text", Access.READ_WRITE),
            Map.entry("statement_event", Access.READ_WRITE),
            Map.entry("analysis_run", Access.READ_WRITE),
            Map.entry("problem", Access.READ_WRITE),
            Map.entry("problem_detection", Access.READ_WRITE),
            Map.entry("n_plus_one_evidence", Access.READ_WRITE),
            Map.entry("full_scan_evidence", Access.READ_WRITE),
            // V24, ADR 0050: facts of the checks of the catalog; no personal data
            Map.entry("problem_fact", Access.EVIDENCE),
            // V29, ADR 0065: counts of the trace per problem and analysis; no personal data
            Map.entry("problem_trace_measure", Access.EVIDENCE),
            Map.entry("recommendation", Access.READ_WRITE),
            Map.entry("index_recommendation", Access.READ_WRITE),
            Map.entry("orm_fix_recommendation", Access.READ_WRITE),
            Map.entry("rewrite_recommendation", Access.READ_WRITE),
            // V30, ADR 0066: batch writes proposals; a row count, no personal data
            Map.entry("batch_write_recommendation", Access.READ_WRITE),
            Map.entry("recommendation_problem", Access.READ_WRITE),
            // V22, ADR 0027: answers of the AI assistant and their recommendations; no personal data
            Map.entry("assistant_answer", Access.EVIDENCE),
            Map.entry("assistant_recommendation", Access.EVIDENCE),
            // V25, ADR 0054: model settings of the assistant; the encrypted key is hidden from app_read
            Map.entry("assistant_model_setting", Access.PERSONAL),
            // V26, ADR 0060: connection status; the digest of the replaced key is hidden from app_read
            Map.entry("collector_contact", Access.PERSONAL),
            // V31, ADR 0063: personal keys of AI agents; the key digest is hidden from app_read
            Map.entry("agent_key", Access.PERSONAL),
            // V33, ADR 0073: members of a project; account ids only, no personal data
            Map.entry("project_member", Access.READ_WRITE),
            // V34, ADR 0076: request times and their hourly totals; route patterns and times, no personal data
            Map.entry("request_event", Access.READ_WRITE),
            Map.entry("endpoint_hourly", Access.READ_WRITE),
            // V53, ADR 0112: hourly totals per query; references, times and counts, no personal data
            Map.entry("query_hourly", Access.READ_WRITE),
            // V54, ADR 0113: unread messages per consumer group and topic; no message, no personal data
            Map.entry("kafka_lag", Access.READ_WRITE),
            // V41, ADR 0091: fix plan of a project; account ids and counts only, no personal data
            Map.entry("fix_plan_item", Access.READ_WRITE),
            // V42, ADR 0092: app_read reads the connection without the token
            Map.entry("repository_connection", Access.PERSONAL),
            // V48, ADR 0102: keys of the GitHub App, encrypted
            Map.entry("github_app", Access.PERSONAL),
            Map.entry("fix_pull_request", Access.READ_WRITE),
            Map.entry("fix_pull_request_item", Access.READ_WRITE),
            Map.entry("recommendation_status_history", Access.READ_ONLY),
            Map.entry("verification_run", Access.READ_WRITE),
            Map.entry("verification_measurement", Access.EVIDENCE),
            Map.entry("verification_verdict", Access.EVIDENCE),
            // V23, ADR 0042: stored scenario versions; inserted by the API, never changed; no personal data
            Map.entry("scenario_version", Access.EVIDENCE),
            Map.entry("audit_log", Access.READ_ONLY),
            Map.entry("flyway_schema_history", Access.MIGRATIONS_ONLY)));


    /**
     * Exact rights of one service group role on a table or view: space-separated privileges, table-level ones as
     * {@code SELECT}, column-level ones as {@code UPDATE(col1,col2)}. Empty = no rights.
     */
    record Rights(String api, String ingest, String worker) {

        String of(String group) {
            return switch (group) {
                case "svc_api" -> api;
                case "svc_ingest" -> ingest;
                case "svc_worker" -> worker;
                default -> throw new IllegalArgumentException(group);
            };
        }
    }

    static final String READ = "SELECT";
    static final String NONE = "";
    static final List<String> SERVICE_GROUPS = List.of("svc_api", "svc_ingest", "svc_worker");

    /**
     * The per-service access decision (V14 to V16) for EVERY table and view of the schema. A migration that adds a
     * table or view must add it here; otherwise {@link #everyRelationHasAServiceDecision} fails. Services get no
     * default privileges, so a missing grant shows up as a difference in {@link #serviceRolesHaveExactlyTheDecidedRights}.
     */
    static final Map<String, Rights> SERVICE_DECISIONS = new TreeMap<>(Map.ofEntries(
            Map.entry("role", new Rights(READ, READ, READ)),
            Map.entry("problem_type", new Rights(READ, READ, READ)),
            Map.entry("problem_status", new Rights(READ, READ, READ)),
            Map.entry("recommendation_kind", new Rights(READ, READ, READ)),
            Map.entry("recommendation_status", new Rights(READ, READ, READ)),
            Map.entry("recommendation_status_transition", new Rights(READ, READ, READ)),
            Map.entry("verification_status", new Rights(READ, READ, READ)),
            Map.entry("verdict", new Rights(READ, READ, READ)),
            Map.entry("user_account", new Rights(
                    "SELECT(created_at,email,full_name,id,idp_subject,is_active,last_login_at,updated_at)"
                            + " INSERT(email,full_name,idp_subject,is_active)"
                            + " UPDATE(email,full_name,idp_subject,is_active,last_login_at,updated_at)",
                    NONE, NONE)),
            Map.entry("user_role", new Rights("SELECT INSERT DELETE", NONE, NONE)),
            Map.entry("project", new Rights("SELECT INSERT UPDATE", "SELECT(id,token_sha256)",
                    "SELECT(created_at,created_by_user_id,id,name,updated_at)")),
            Map.entry("database_snapshot", new Rights("SELECT INSERT UPDATE(file_deleted_at)", NONE, READ)),
            Map.entry("ingest_batch", new Rights(READ, "SELECT INSERT", READ)),
            Map.entry("mapping_report", new Rights("SELECT(project_id,received_at)", "SELECT INSERT", READ)),
            Map.entry("version_test", new Rights(READ, "SELECT INSERT", NONE)),
            Map.entry("endpoint", new Rights(READ, "SELECT INSERT", READ)),
            Map.entry("code_location", new Rights(READ, "SELECT INSERT", READ)),
            Map.entry("query_fingerprint", new Rights(READ, "SELECT INSERT", READ)),
            Map.entry("statement_text", new Rights(READ, "SELECT INSERT", READ)),
            Map.entry("statement_event", new Rights(READ, "SELECT INSERT", READ)),
            Map.entry("analysis_run", new Rights(READ, NONE, "SELECT INSERT UPDATE")),
            Map.entry("problem", new Rights("SELECT UPDATE(status,wont_fix_at,wont_fix_by_user_id,wont_fix_reason)", NONE,
                    "SELECT INSERT UPDATE")),
            Map.entry("problem_detection", new Rights(READ, NONE, "SELECT INSERT")),
            Map.entry("n_plus_one_evidence", new Rights(READ, NONE, "SELECT INSERT")),
            Map.entry("full_scan_evidence", new Rights(READ, NONE, "SELECT INSERT")),
            Map.entry("problem_fact", new Rights(READ, NONE, "SELECT INSERT")),
            Map.entry("problem_trace_measure", new Rights(READ, NONE, "SELECT INSERT")),
            Map.entry("recommendation", new Rights("SELECT UPDATE(status)", NONE,
                    "SELECT INSERT UPDATE(before_sql,problem_id,status,summary)")),
            Map.entry("recommendation_problem", new Rights(READ, NONE, "SELECT INSERT")),
            Map.entry("assistant_answer", new Rights(READ, NONE, "SELECT INSERT")),
            Map.entry("assistant_recommendation", new Rights(READ, NONE, "SELECT INSERT")),
            Map.entry("assistant_model_setting", new Rights("SELECT INSERT UPDATE DELETE", NONE, NONE)),
            Map.entry("collector_contact", new Rights(
                    "SELECT INSERT UPDATE(last_rejected_at,previous_token_hint,previous_token_sha256,rejected_count)",
                    "SELECT INSERT UPDATE(last_data_at,last_rejected_at,last_seen_at,rejected_count)", NONE)),
            Map.entry("agent_key", new Rights("SELECT INSERT UPDATE(last_used_at,revoked_at)", NONE, NONE)),
            Map.entry("fix_plan_item", new Rights(
                    "SELECT INSERT DELETE UPDATE(after_duration_ns,after_executions,after_held_max_ns,"
                            + "after_held_median_ns,after_requests,after_statements,code_changed_at,"
                            + "code_changed_by_user_id,fixed_at)", NONE, NONE)),
            Map.entry("github_app", new Rights("SELECT INSERT UPDATE", NONE, NONE)),
            Map.entry("repository_connection", new Rights("SELECT INSERT UPDATE DELETE", NONE, NONE)),
            Map.entry("fix_pull_request", new Rights("SELECT INSERT UPDATE(branch,checks,failure,finished_at,"
                    + "looked_at,number,run_id,status,url)", NONE, NONE)),
            Map.entry("fix_pull_request_item", new Rights("SELECT INSERT", NONE, NONE)),
            Map.entry("project_member", new Rights("SELECT INSERT DELETE", NONE, NONE)),
            Map.entry("request_event", new Rights(READ, "SELECT INSERT UPDATE(database_ns,statement_count)", READ)),
            Map.entry("endpoint_hourly", new Rights(READ, "SELECT INSERT UPDATE(database_ns,duration_ns,"
                    + "failed,max_duration_ns,min_duration_ns,outcomes,requests,retried,statement_count,waited_ns,waits)",
                    NONE)),
            Map.entry("kafka_lag", new Rights(READ, "SELECT INSERT UPDATE(messages,reported_at)", NONE)),
            Map.entry("query_hourly", new Rights(READ, "SELECT INSERT UPDATE(duration_ns,executions,failed,"
                    + "max_duration_ns,min_duration_ns,rows_counted,rows_read)", NONE)),
            Map.entry("index_recommendation", new Rights(READ, NONE, "SELECT INSERT UPDATE")),
            Map.entry("orm_fix_recommendation", new Rights(READ, NONE, "SELECT INSERT UPDATE")),
            Map.entry("rewrite_recommendation", new Rights(READ, NONE, "SELECT INSERT UPDATE")),
            Map.entry("batch_write_recommendation", new Rights(READ, NONE, "SELECT INSERT UPDATE")),
            Map.entry("recommendation_status_history", new Rights(READ, NONE, NONE)),
            Map.entry("verification_run", new Rights("SELECT INSERT UPDATE(status)", NONE,
                    "SELECT UPDATE(batch_form,cpu_limit,evidence,failure_reason,finished_at,image_digest,latency_ms,"
                            + "memory_limit_mb,order_seed,progress_run,progress_step,repetitions,started_at,status,synthesis_seed,warmup_runs)")),
            Map.entry("verification_measurement", new Rights(READ, NONE, "SELECT INSERT")),
            Map.entry("verification_verdict", new Rights(READ, NONE, "SELECT INSERT")),
            Map.entry("scenario_version", new Rights("SELECT INSERT", NONE, READ)),
            Map.entry("audit_log", new Rights(NONE, NONE, NONE)),
            Map.entry("flyway_schema_history", new Rights(NONE, NONE, NONE)),
            Map.entry("v_user_account_masked", new Rights(READ, NONE, NONE)),
            Map.entry("v_problem_list", new Rights(READ, NONE, NONE)),
            Map.entry("v_verification_summary", new Rights(READ, NONE, NONE)),
            Map.entry("v_recommendation_overview", new Rights(READ, NONE, NONE)),
            Map.entry("mv_endpoint_daily_stats", new Rights(READ, NONE, NONE))));

    /** Functions and procedures each service group may execute; every other routine is denied to all three. */
    static final Map<String, Set<String>> SERVICE_ROUTINES = Map.of(
            "svc_api", Set.of("mask_email(text)", "mask_full_name(text)", "current_platform_user_id()",
                    "duration_bucket(bigint)"),
            "svc_ingest", Set.of("duration_bucket(bigint)"),
            "svc_worker", Set.of("complete_analysis_run(bigint)", "refresh_endpoint_daily_stats()"));

    static final JdbcTemplate report = new JdbcTemplate(new SimpleDriverDataSource(new org.postgresql.Driver(),
            platformJdbcUrl(), DB_REPORT_USER, DB_REPORT_PASSWORD));

    /** A platform database with the demo data (R__test_data.sql), for the service roles' behaviour checks. */
    static String servicesUrl;

    @BeforeAll
    static void databaseWithTestData() {
        servicesUrl = createPlatformDatabase("qopt_service_rights");
        Flyway.configure().dataSource(servicesUrl, DB_ADMIN_USER, DB_ADMIN_PASSWORD)
                .locations("classpath:db/migration", "classpath:db/testdata").load().migrate();
    }

    private static void denied(Runnable call) {
        assertThatThrownBy(call::run).rootCause().isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("42501");
    }

    private boolean privilege(String role, String table, String privilege) {
        return Boolean.TRUE.equals(adminJdbc.queryForObject("SELECT has_table_privilege(?, ?, ?)", Boolean.class,
                role, "public." + table, privilege));
    }

    @Test
    void everyTableHasAnAccessDecision() {
        // read as the owner: information_schema shows a user only the tables it has rights on
        Set<String> tables = Set.copyOf(adminJdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE'""", String.class));
        assertThat(tables).as("tables without an access decision in DatabasePrivilegesIT.DECISIONS")
                .isSubsetOf(DECISIONS.keySet());
        assertThat(DECISIONS.keySet()).as("decisions for tables that no longer exist").isSubsetOf(tables);
    }

    static Stream<Arguments> decisions() {
        return DECISIONS.entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("decisions")
    void rolesHaveExactlyTheDecidedRights(String table, Access access) {
        boolean reportSelects = privilege("qopt_report", table, "SELECT");
        switch (access) {
            case READ_WRITE, EVIDENCE -> assertThat(reportSelects).isTrue();
            case READ_ONLY -> {
                assertThat(reportSelects).isTrue();
                // reference data, history and audit: no service writes them (the triggers write as the owner)
                for (String group : SERVICE_GROUPS) {
                    assertThat(List.of(privilege(group, table, "INSERT"), privilege(group, table, "UPDATE"),
                            privilege(group, table, "DELETE"))).as(group).containsOnly(false);
                }
            }
            case PERSONAL -> assertThat(reportSelects).as("whole-table SELECT for the read-only role").isFalse();
            case MIGRATIONS_ONLY -> assertThat(reportSelects).isFalse();
        }
        if (access == Access.EVIDENCE) {
            for (String group : SERVICE_GROUPS) {
                assertThat(privilege(group, table, "UPDATE")).as(group).isFalse();
            }
        }
        // the group of the removed platform has no rights at all (V18); nobody but the owner may empty a table
        assertThat(List.of(privilege("app_write", table, "INSERT"), privilege("app_write", table, "UPDATE"),
                privilege("app_write", table, "DELETE"), privilege("app_write", table, "TRUNCATE"),
                privilege("app_write", table, "REFERENCES"), privilege("app_write", table, "TRIGGER")))
                .containsOnly(false);
        assertThat(privilege("qopt_report", table, "TRUNCATE")).isFalse();
        for (String group : SERVICE_GROUPS) {
            assertThat(privilege(group, table, "TRUNCATE")).as(group).isFalse();
        }
    }

    @Test
    void readOnlyRoleReadsMaskedDataAndIsDeniedPersonalDataSecretsAndWrites() {
        insertProject("petclinic");
        assertThat(report.queryForObject("SELECT count(*) FROM v_problem_list", Integer.class)).isZero();
        assertThat(report.queryForObject("SELECT count(*) FROM v_verification_summary", Integer.class)).isZero();
        assertThat(report.queryForList("SELECT email_masked FROM v_user_account_masked", String.class))
                .isNotEmpty().allSatisfy(masked -> assertThat(masked).contains("***@"));
        assertThat(report.queryForList("SELECT id, is_active FROM user_account")).isNotEmpty();
        assertThat(report.queryForObject("SELECT name FROM project", String.class)).isEqualTo("petclinic");
        // the cases of sql/91_check_read_role.sql
        for (String denied : List.of(
                "SELECT email FROM user_account",
                "SELECT full_name FROM user_account",
                "SELECT password_hash FROM user_account",
                "SELECT token_sha256 FROM project",
                "SELECT api_key_encrypted FROM assistant_model_setting",
                "SELECT token_encrypted FROM repository_connection",
                "SELECT private_key_encrypted FROM github_app",
                "SELECT previous_token_sha256 FROM collector_contact",
                "SELECT key_sha256 FROM agent_key",
                "INSERT INTO project (name, token_sha256) VALUES ('x', sha256('x'))",
                "UPDATE recommendation SET summary = 'x'",
                "DELETE FROM statement_event",
                "CREATE TABLE public.hack (id int)",
                "DROP TABLE audit_log",
                "CALL complete_analysis_run(1)")) {
            denied(() -> report.execute(denied));
        }
    }

    /**
     * The privilege cases that {@code sql/90_check_constraints.sql} had while it ran as the platform's role: no service
     * may change reference data, history, audit or evidence, empty a table, refresh the materialized view directly or
     * read Flyway's history.
     */
    @Test
    void noServiceCanChangeReferenceDataHistoryAuditOrEvidence() {
        for (String[] login : new String[][] {{DB_API_USER, DB_API_PASSWORD}, {DB_INGEST_USER, DB_INGEST_PASSWORD},
                {DB_WORKER_USER, DB_WORKER_PASSWORD}}) {
            for (String denied : List.of(
                    "DELETE FROM verdict WHERE code = 'NEUTRAL'",
                    "INSERT INTO role (code, name, description) VALUES ('X', 'X', 'X')",
                    "DELETE FROM audit_log",
                    "INSERT INTO audit_log (action, table_name, row_pk) VALUES ('INSERT', 'x', '1')",
                    "UPDATE recommendation_status_history SET new_status = 'ACCEPTED'",
                    "UPDATE verification_measurement SET duration_ns = 1",
                    "UPDATE verification_verdict SET ci_upper = ratio / 2",
                    "TRUNCATE statement_event",
                    "REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats",
                    "SELECT * FROM flyway_schema_history")) {
                deniedAs(login[0], login[1], denied);
            }
        }
    }

    /** V18: the group of the removed qopt-platform keeps no right, no default privilege and no TEMPORARY. */
    @Test
    void groupOfTheRemovedPlatformHasNoRights() {
        assertThat(adminJdbc.queryForList("""
                SELECT c.relname FROM pg_class c
                WHERE c.relnamespace = 'public'::regnamespace AND c.relkind IN ('r', 'v', 'm', 'S')
                  AND EXISTS (SELECT 1 FROM aclexplode(c.relacl) a WHERE a.grantee = 'app_write'::regrole)""",
                String.class)).as("relations with a grant to app_write").isEmpty();
        assertThat(adminJdbc.queryForList("""
                SELECT c.relname || '.' || a.attname FROM pg_attribute a JOIN pg_class c ON c.oid = a.attrelid
                WHERE c.relnamespace = 'public'::regnamespace
                  AND EXISTS (SELECT 1 FROM aclexplode(a.attacl) x WHERE x.grantee = 'app_write'::regrole)""",
                String.class)).as("columns with a grant to app_write").isEmpty();
        assertThat(adminJdbc.queryForList("""
                SELECT p.oid::regprocedure::text FROM pg_proc p
                WHERE p.pronamespace = 'public'::regnamespace
                  AND EXISTS (SELECT 1 FROM aclexplode(p.proacl) a WHERE a.grantee = 'app_write'::regrole)""",
                String.class)).as("routines executable by app_write").isEmpty();
        assertThat(adminJdbc.queryForList("""
                SELECT d.defaclobjtype::text FROM pg_default_acl d
                WHERE EXISTS (SELECT 1 FROM aclexplode(d.defaclacl) a WHERE a.grantee = 'app_write'::regrole)""",
                String.class)).as("default privileges for app_write").isEmpty();
        assertThat(adminJdbc.queryForObject("SELECT has_database_privilege('app_write', 'qopt', 'TEMPORARY')",
                Boolean.class)).isFalse();
        assertThat(adminJdbc.queryForObject("SELECT rolcanlogin FROM pg_roles WHERE rolname = 'app_write'",
                Boolean.class)).isFalse();
        assertThat(adminJdbc.queryForList("""
                SELECT u.rolname FROM pg_auth_members m JOIN pg_roles u ON u.oid = m.member
                WHERE m.roleid = 'app_write'::regrole""", String.class)).as("members of app_write").isEmpty();
        assertThat(adminJdbc.queryForObject("SELECT count(*) FROM pg_roles WHERE rolname = 'qopt_app'",
                Integer.class)).as("the platform's login role is not created any more").isZero();
    }

    static final List<String> PLATFORM_ROLES = List.of("app_admin", "app_read", "app_write",
            "qopt_report", "svc_api", "svc_ingest", "svc_worker", "qopt_api", "qopt_ingest", "qopt_worker", "keycloak",
            DB_MONITOR_USER);

    @Test
    void noPlatformRoleIsASuperuser() {
        String in = PLATFORM_ROLES.stream().map(r -> "'" + r + "'").collect(Collectors.joining(", "));
        List<Map<String, Object>> roles = adminJdbc.queryForList("SELECT rolname FROM pg_roles WHERE rolname IN ("
                + in + ") AND (rolsuper OR rolcreaterole OR rolcreatedb OR rolbypassrls OR rolreplication)");
        assertThat(roles).isEmpty();
        assertThat(adminJdbc.queryForObject("SELECT count(*) FROM pg_roles WHERE rolname IN (" + in + ")",
                Integer.class)).isEqualTo(PLATFORM_ROLES.size());
    }

    @Test
    void aTableCreatedByAMigrationGetsTheDefaultRights() {
        adminJdbc.execute("CREATE TABLE it_new_object (id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, note text)");
        try {
            assertThat(privilege("app_read", "it_new_object", "SELECT")).isTrue();
            assertThat(privilege("app_read", "it_new_object", "INSERT")).isFalse();
            assertThat(privilege("app_write", "it_new_object", "INSERT")).as("no default rights since V18").isFalse();
            assertThat(privilege("app_write", "it_new_object", "TRUNCATE")).isFalse();
            // the services get nothing by default: each migration grants them explicitly (V14)
            for (String group : SERVICE_GROUPS) {
                assertThat(actualRights(group, "it_new_object")).as(group).isEmpty();
            }
            adminJdbc.update("INSERT INTO it_new_object (note) VALUES ('row of the owner')");
            assertThat(report.queryForObject("SELECT count(*) FROM it_new_object", Integer.class)).isEqualTo(1);
            // ... and the guard notices the table has no decision yet
            Set<String> tables = adminJdbc.queryForList("""
                    SELECT table_name FROM information_schema.tables
                    WHERE table_schema = 'public' AND table_type = 'BASE TABLE'""", String.class).stream()
                    .collect(Collectors.toSet());
            assertThat(tables).contains("it_new_object").isNotEqualTo(DECISIONS.keySet());
        } finally {
            adminJdbc.execute("DROP TABLE it_new_object");
        }
    }

    @Test
    void newFunctionsAreNotExecutableByPublic() {
        adminJdbc.execute("CREATE FUNCTION it_new_function() RETURNS int LANGUAGE sql AS 'SELECT 1'");
        try {
            for (JdbcTemplate role : List.of(report, apiJdbc, ingestJdbc, workerJdbc)) {
                denied(() -> role.queryForObject("SELECT it_new_function()", Integer.class));
            }
        } finally {
            adminJdbc.execute("DROP FUNCTION it_new_function()");
        }
    }

    // ------------------------------------------------------------------ service roles (V14 to V16, ADR 0017)

    @Test
    void everyRelationHasAServiceDecision() {
        Set<String> relations = Set.copyOf(adminJdbc.queryForList("""
                SELECT relname FROM pg_class
                WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r', 'v', 'm')""", String.class));
        assertThat(relations).as("tables and views without a decision in DatabasePrivilegesIT.SERVICE_DECISIONS")
                .isSubsetOf(SERVICE_DECISIONS.keySet());
        assertThat(SERVICE_DECISIONS.keySet()).as("decisions for relations that no longer exist")
                .isSubsetOf(relations);
        assertThat(DECISIONS.keySet()).as("every table decided for the platform roles is decided for the services")
                .isSubsetOf(SERVICE_DECISIONS.keySet());
    }

    /** Table- and column-level rights of a group role on a relation, in the notation of {@link Rights}. */
    private static Set<String> actualRights(String group, String relation) {
        Set<String> rights = new TreeSet<>(adminJdbc.queryForList("""
                SELECT a.privilege_type FROM pg_class c, aclexplode(c.relacl) a
                WHERE c.oid = ?::regclass AND a.grantee = ?::regrole""", String.class, "public." + relation, group));
        adminJdbc.query("""
                SELECT a.privilege_type, string_agg(att.attname, ',' ORDER BY att.attname) AS columns
                  FROM pg_attribute att, aclexplode(att.attacl) a
                 WHERE att.attrelid = ?::regclass AND a.grantee = ?::regrole AND att.attnum > 0
                   AND NOT att.attisdropped
                 GROUP BY a.privilege_type""",
                (ResultSet rs) -> {
                    rights.add(rs.getString(1) + "(" + rs.getString(2) + ")");
                }, "public." + relation, group);
        return rights;
    }

    private static Set<String> expectedRights(String decision) {
        return decision.isBlank() ? Set.of() : new TreeSet<>(Arrays.asList(decision.trim().split("\\s+")));
    }

    static Stream<Arguments> serviceDecisions() {
        return SERVICE_DECISIONS.entrySet().stream().flatMap(e -> SERVICE_GROUPS.stream()
                .map(group -> Arguments.of(e.getKey(), group, e.getValue().of(group))));
    }

    @ParameterizedTest(name = "{0}: {1} {2}")
    @MethodSource("serviceDecisions")
    void serviceRolesHaveExactlyTheDecidedRights(String relation, String group, String decision) {
        assertThat(actualRights(group, relation)).as("%s on %s", group, relation)
                .containsExactlyInAnyOrderElementsOf(expectedRights(decision));
    }

    @Test
    void serviceRolesExecuteOnlyTheDecidedRoutines() {
        List<String> routines = adminJdbc.queryForList(
                "SELECT p.oid::regprocedure::text FROM pg_proc p WHERE p.pronamespace = 'public'::regnamespace",
                String.class);
        assertThat(routines).contains("refresh_endpoint_daily_stats()");
        for (String group : SERVICE_GROUPS) {
            Set<String> executable = routines.stream()
                    .filter(r -> Boolean.TRUE.equals(adminJdbc.queryForObject(
                            "SELECT has_function_privilege(?, ?::regprocedure, 'EXECUTE')", Boolean.class, group, r)))
                    .collect(Collectors.toSet());
            assertThat(executable).as(group).containsExactlyInAnyOrderElementsOf(SERVICE_ROUTINES.get(group));
        }
    }

    @Test
    void loginRolesOfTheServicesBelongOnlyToTheirGroup() {
        for (String[] pair : new String[][] {{"qopt_api", "svc_api"}, {"qopt_ingest", "svc_ingest"},
                {"qopt_worker", "svc_worker"}}) {
            assertThat(adminJdbc.queryForList("""
                    SELECT g.rolname FROM pg_auth_members m
                    JOIN pg_roles g ON g.oid = m.roleid JOIN pg_roles u ON u.oid = m.member
                    WHERE u.rolname = ?""", String.class, pair[0])).as(pair[0]).containsExactly(pair[1]);
            assertThat(adminJdbc.queryForObject("SELECT rolcanlogin FROM pg_roles WHERE rolname = ?", Boolean.class,
                    pair[1])).as(pair[1] + " can log in").isFalse();
        }
        // no temporary tables for the services, no access to the Keycloak database
        for (String role : List.of("qopt_api", "qopt_ingest", "qopt_worker")) {
            assertThat(adminJdbc.queryForObject("SELECT has_database_privilege(?, 'qopt', 'CONNECT')",
                    Boolean.class, role)).isTrue();
            assertThat(adminJdbc.queryForObject("SELECT has_database_privilege(?, 'qopt', 'TEMPORARY')",
                    Boolean.class, role)).isFalse();
            assertThat(adminJdbc.queryForObject("SELECT has_database_privilege(?, 'keycloak', 'CONNECT')",
                    Boolean.class, role)).isFalse();
        }
    }

    /**
     * The monitoring role of postgres_exporter (ADR 0023, step B14): member of {@code pg_monitor} only, CONNECT on
     * {@code qopt}, no right on any platform table, view, sequence or function and no usage of the schema.
     */
    @Test
    void monitoringRoleReadsServerStatisticsAndNoPlatformData() throws SQLException {
        assertThat(adminJdbc.queryForList("""
                SELECT g.rolname FROM pg_auth_members m
                JOIN pg_roles g ON g.oid = m.roleid JOIN pg_roles u ON u.oid = m.member
                WHERE u.rolname = ?""", String.class, DB_MONITOR_USER)).containsExactly("pg_monitor");
        assertThat(adminJdbc.queryForObject("SELECT has_database_privilege(?, 'qopt', 'CONNECT')", Boolean.class,
                DB_MONITOR_USER)).isTrue();
        assertThat(adminJdbc.queryForObject("SELECT has_database_privilege(?, 'qopt', 'TEMPORARY')", Boolean.class,
                DB_MONITOR_USER)).isFalse();
        assertThat(adminJdbc.queryForObject("SELECT has_database_privilege(?, 'keycloak', 'CONNECT')", Boolean.class,
                DB_MONITOR_USER)).isFalse();
        assertThat(adminJdbc.queryForObject("SELECT has_schema_privilege(?, 'public', 'USAGE')", Boolean.class,
                DB_MONITOR_USER)).isFalse();
        assertThat(adminJdbc.queryForList("""
                SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p', 'v', 'm', 'S')
                  AND (has_table_privilege(?, c.oid, 'SELECT') OR has_table_privilege(?, c.oid, 'INSERT')
                       OR has_any_column_privilege(?, c.oid, 'SELECT'))""", String.class,
                DB_MONITOR_USER, DB_MONITOR_USER, DB_MONITOR_USER)).as("platform relations readable by qopt_monitor")
                .isEmpty();
        assertThat(adminJdbc.queryForList("""
                SELECT p.oid::regprocedure::text FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
                WHERE n.nspname = 'public' AND has_function_privilege(?, p.oid, 'EXECUTE')""", String.class,
                DB_MONITOR_USER)).as("platform functions executable by qopt_monitor").isEmpty();

        // what postgres_exporter reads on a scrape, as the role itself
        try (Connection c = DriverManager.getConnection(platformJdbcUrl(), DB_MONITOR_USER, DB_MONITOR_PASSWORD);
             Statement s = c.createStatement()) {
            try (ResultSet rs = s.executeQuery("SELECT numbackends FROM pg_stat_database WHERE datname = 'qopt'")) {
                assertThat(rs.next()).isTrue();
            }
            assertThatThrownBy(() -> s.executeQuery("SELECT count(*) FROM public.project"))
                    .isInstanceOf(SQLException.class)
                    .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("42501");
        }
    }

    @Test
    void keycloakHasItsOwnDatabaseAndNoAccessToThePlatformDatabase() {
        assertThat(adminJdbc.queryForObject(
                "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = 'keycloak'", String.class))
                .isEqualTo("keycloak");
        assertThat(adminJdbc.queryForObject("SELECT has_database_privilege('keycloak', 'qopt', 'CONNECT')",
                Boolean.class)).isFalse();
        assertThat(adminJdbc.queryForObject("SELECT has_database_privilege('qopt_report', 'keycloak', 'CONNECT')",
                Boolean.class)).isFalse();
    }

    /**
     * Runs statements as a login role in the database with demo data, in one transaction that is rolled back, and
     * returns the first column of the first row of the last statement (or its update count).
     */
    private static Object as(String user, String password, String... statements) throws SQLException {
        try (Connection c = DriverManager.getConnection(servicesUrl, user, password)) {
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                Object last = null;
                for (String sql : statements) {
                    if (s.execute(sql)) {
                        try (ResultSet rs = s.getResultSet()) {
                            last = rs.next() ? rs.getObject(1) : null;
                        }
                    } else {
                        last = s.getUpdateCount();
                    }
                }
                return last;
            } finally {
                c.rollback();
            }
        }
    }

    private static void deniedAs(String user, String password, String sql) {
        assertThatThrownBy(() -> as(user, password, sql)).as("%s: %s", user, sql).isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("42501");
    }

    @Test
    void ingestRoleStoresWorkloadAndCannotReadUsersOrAnalysis() throws SQLException {
        assertThat(as(DB_INGEST_USER, DB_INGEST_PASSWORD,
                "SELECT count(*) FROM project WHERE token_sha256 = sha256('unknown')")).isEqualTo(0L);
        assertThat(as(DB_INGEST_USER, DB_INGEST_PASSWORD, """
                INSERT INTO endpoint (project_id, name) SELECT id, 'GET /it' FROM project ORDER BY id LIMIT 1
                ON CONFLICT (project_id, name) DO NOTHING RETURNING id""")).isNotNull();
        for (String denied : List.of(
                "SELECT count(*) FROM user_account",
                "SELECT email FROM user_account",
                "SELECT name FROM project",
                "SELECT count(*) FROM problem",
                "SELECT count(*) FROM v_problem_list",
                "UPDATE endpoint SET name = 'x'",
                "DELETE FROM statement_event",
                "TRUNCATE statement_event",
                "INSERT INTO analysis_run (project_id, started_at, finished_at, statements, requests,"
                        + " n_plus_one_threshold, full_scan_row_threshold, full_scan_status, plans_explained,"
                        + " plans_failed) SELECT id, now(), now(), 0, 0, 10, 10000, 'SKIPPED', 0, 0 FROM project",
                "CALL complete_analysis_run(1)",
                "SELECT refresh_endpoint_daily_stats()",
                "CREATE TEMPORARY TABLE it_tmp (id int)")) {
            deniedAs(DB_INGEST_USER, DB_INGEST_PASSWORD, denied);
        }
    }

    @Test
    void workerRoleRunsAVerificationToItsVerdictAndRefreshesTheStatistics() throws SQLException {
        // claim the queued job, add a measurement, store the verdict: the triggers finish the job and mark the
        // recommendation VERIFIED, all with the worker's rights
        Object status = as(DB_WORKER_USER, DB_WORKER_PASSWORD,
                "UPDATE verification_run SET status = 'RUNNING', started_at = now() WHERE status = 'QUEUED'",
                """
                INSERT INTO verification_measurement (verification_run_id, sequence_no, variant, is_warmup,
                                                      duration_ns, statement_count)
                SELECT id, 1, 'BEFORE', false, 1000, 1 FROM verification_run WHERE status = 'RUNNING'""",
                """
                INSERT INTO verification_verdict (verification_run_id, verdict, ratio, ci_lower, ci_upper, welch_df,
                                                  baseline_cv, harmful)
                SELECT id, 'IMPROVES', 0.5, 0.4, 0.6, 10, 0.01, false FROM verification_run WHERE status = 'RUNNING'
                RETURNING verification_run_id""",
                """
                SELECT v.status || '/' || r.status FROM verification_run v JOIN recommendation r
                    ON r.id = v.recommendation_id
                WHERE v.id = (SELECT max(verification_run_id) FROM verification_verdict)""");
        assertThat(status).isEqualTo("DONE/VERIFIED");
        // the first refresh of the view created WITH NO DATA is a plain one, the second runs CONCURRENTLY
        assertThat(as(DB_WORKER_USER, DB_WORKER_PASSWORD, "SELECT refresh_endpoint_daily_stats()",
                "SELECT refresh_endpoint_daily_stats()", "SELECT 'refreshed'")).isEqualTo("refreshed");
        // the procedure is executable: an unknown run fails with its own error, not with "permission denied"
        assertThatThrownBy(() -> as(DB_WORKER_USER, DB_WORKER_PASSWORD, "CALL complete_analysis_run(-1)"))
                .isInstanceOf(SQLException.class).extracting(e -> ((SQLException) e).getSQLState())
                .isEqualTo("P0002");
        for (String denied : List.of(
                "UPDATE user_role SET role_code = 'DBA'",
                "SELECT count(*) FROM user_account",
                "SELECT token_sha256 FROM project",
                "SELECT id FROM project ORDER BY id LIMIT 1 FOR UPDATE",
                "UPDATE verification_run SET recommendation_id = recommendation_id",
                "UPDATE verification_run SET requested_by_user_id = NULL",
                "UPDATE verification_measurement SET duration_ns = 1",
                "DELETE FROM verification_verdict",
                "DELETE FROM problem",
                "INSERT INTO endpoint (project_id, name) SELECT id, 'x' FROM project",
                "INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, order_seed, synthesis_seed)"
                        + " SELECT project_id, recommendation_id, snapshot_id, 1, 1 FROM verification_run",
                "SELECT count(*) FROM v_user_account_masked",
                "SELECT count(*) FROM audit_log",
                "REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats",
                "SELECT * FROM flyway_schema_history")) {
            deniedAs(DB_WORKER_USER, DB_WORKER_PASSWORD, denied);
        }
    }

    @Test
    void apiRoleManagesUsersAndRequestsButNeverTouchesPasswordHashesOrResults() throws SQLException {
        // an account created for a Keycloak user has no platform password (V16)
        assertThat(as(DB_API_USER, DB_API_PASSWORD, """
                INSERT INTO user_account (email, full_name, idp_subject)
                VALUES ('kc.user@example.org', 'Keycloak User', '0b5f1c9e-3c1d-4d61-9a43-6f1e2f7d8a10')""",
                "SELECT email || '/' || idp_subject FROM user_account WHERE email = 'kc.user@example.org'"))
                .isEqualTo("kc.user@example.org/0b5f1c9e-3c1d-4d61-9a43-6f1e2f7d8a10");
        // a queued verification can be cancelled; afterwards a new one of the same recommendation can be queued
        assertThat(as(DB_API_USER, DB_API_PASSWORD,
                "UPDATE verification_run SET status = 'CANCELLED' WHERE status = 'QUEUED'",
                """
                INSERT INTO verification_run (project_id, recommendation_id, snapshot_id, order_seed, synthesis_seed)
                SELECT project_id, recommendation_id, snapshot_id, 1, 1 FROM verification_run
                WHERE status = 'CANCELLED' RETURNING status""")).isEqualTo("QUEUED");
        assertThat(as(DB_API_USER, DB_API_PASSWORD, "SELECT count(*) FROM v_user_account_masked")).isNotEqualTo(0L);
        assertThat(as(DB_API_USER, DB_API_PASSWORD, "SELECT count(*) FROM v_problem_list")).isNotEqualTo(0L);
        assertThat(as(DB_API_USER, DB_API_PASSWORD, "SELECT count(*) FROM v_recommendation_overview"))
                .isNotEqualTo(0L);
        for (String denied : List.of(
                "SELECT password_hash FROM user_account",
                "SELECT * FROM user_account",
                "UPDATE user_account SET password_hash = NULL",
                "DELETE FROM user_account",
                "DELETE FROM project",
                "UPDATE recommendation SET summary = 'x'",
                "UPDATE verification_run SET failure_reason = 'x'",
                "INSERT INTO verification_verdict (verification_run_id, verdict, ratio, ci_lower, ci_upper, welch_df,"
                        + " baseline_cv, harmful) SELECT id, 'IMPROVES', 1, 1, 1, 1, 0, false FROM verification_run",
                "INSERT INTO problem (project_id, problem_key, type, fingerprint_id)"
                        + " SELECT project_id, repeat('a', 64), 'N_PLUS_ONE', id FROM query_fingerprint",
                "INSERT INTO statement_event (project_id, batch_id, statement_text_id, started_at, duration_ns)"
                        + " SELECT 1, 1, 1, now(), 1",
                "SELECT count(*) FROM audit_log",
                "SELECT refresh_endpoint_daily_stats()",
                "REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats",
                "CALL complete_analysis_run(1)",
                "TRUNCATE project",
                "CREATE TABLE public.hack (id int)")) {
            deniedAs(DB_API_USER, DB_API_PASSWORD, denied);
        }
    }
}
