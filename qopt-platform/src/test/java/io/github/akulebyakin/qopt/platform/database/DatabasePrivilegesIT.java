package io.github.akulebyakin.qopt.platform.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

/**
 * Access rights of V12 (docs/database/security.md, GitHub issue #49), checked as the real login roles: the read-only
 * role {@code qopt_report} ({@code sql/91_check_read_role.sql}), the application role {@code qopt_app}, the
 * superuser rule and default privileges ({@code sql/92_check_admin_and_superuser.sql}), and a guard that every table
 * has an explicit access decision. Needs Docker.
 */
class DatabasePrivilegesIT extends AbstractPostgresIT {

    /** How the two roles may use a table. */
    enum Access {
        /** app_read reads it, app_write writes it: operational data. */
        READ_WRITE,
        /** Readable by app_read, read-only for app_write: reference data, append-only history and audit. */
        READ_ONLY,
        /** Holds personal data or secrets: app_read only through masked views or non-personal columns. */
        PERSONAL,
        /** Evidence of a verification: inserted and deleted with its job, never updated. */
        EVIDENCE,
        /** Used only by migrations. */
        MIGRATIONS_ONLY
    }

    /**
     * The access decision for EVERY table of the schema. A migration that adds a table must add it here after
     * following the checklist in security.md section 3; otherwise {@link #everyTableHasAnAccessDecision} fails.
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
            Map.entry("recommendation", Access.READ_WRITE),
            Map.entry("index_recommendation", Access.READ_WRITE),
            Map.entry("orm_fix_recommendation", Access.READ_WRITE),
            Map.entry("rewrite_recommendation", Access.READ_WRITE),
            Map.entry("recommendation_status_history", Access.READ_ONLY),
            Map.entry("verification_run", Access.READ_WRITE),
            Map.entry("verification_measurement", Access.EVIDENCE),
            Map.entry("verification_verdict", Access.EVIDENCE),
            Map.entry("audit_log", Access.READ_ONLY),
            Map.entry("flyway_schema_history", Access.MIGRATIONS_ONLY)));

    static final JdbcTemplate report = new JdbcTemplate(new SimpleDriverDataSource(new org.postgresql.Driver(),
            platformJdbcUrl(), DB_REPORT_USER, DB_REPORT_PASSWORD));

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
        boolean appInserts = privilege("qopt_app", table, "INSERT");
        boolean appUpdates = privilege("qopt_app", table, "UPDATE");
        boolean appDeletes = privilege("qopt_app", table, "DELETE");
        switch (access) {
            case READ_WRITE -> assertThat(List.of(reportSelects, appInserts, appUpdates, appDeletes))
                    .containsOnly(true);
            case READ_ONLY -> {
                assertThat(reportSelects).isTrue();
                assertThat(List.of(appInserts, appUpdates, appDeletes)).containsOnly(false);
            }
            case PERSONAL -> {
                assertThat(reportSelects).as("whole-table SELECT for the read-only role").isFalse();
                assertThat(privilege("qopt_app", table, "SELECT")).isTrue();
                assertThat(appInserts).isTrue();
            }
            case EVIDENCE -> {
                assertThat(reportSelects).isTrue();
                assertThat(appInserts).isTrue();
                assertThat(appDeletes).isTrue();
                assertThat(appUpdates).isFalse();
            }
            case MIGRATIONS_ONLY -> assertThat(List.of(reportSelects, appInserts, appUpdates, appDeletes,
                    privilege("qopt_app", table, "SELECT"))).containsOnly(false);
        }
        // nobody but the owner may empty or restructure a table
        assertThat(privilege("qopt_app", table, "TRUNCATE")).isFalse();
        assertThat(privilege("qopt_report", table, "TRUNCATE")).isFalse();
    }

    @Test
    void readOnlyRoleReadsMaskedDataAndIsDeniedPersonalDataSecretsAndWrites() throws Exception {
        registerProject("petclinic");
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
                "INSERT INTO project (name, token_sha256) VALUES ('x', sha256('x'))",
                "UPDATE recommendation SET summary = 'x'",
                "DELETE FROM statement_event",
                "CREATE TABLE public.hack (id int)",
                "DROP TABLE audit_log",
                "CALL complete_analysis_run(1)")) {
            denied(() -> report.execute(denied));
        }
    }

    @Test
    void applicationRoleCannotChangeReferenceDataHistoryAuditOrEvidence() {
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
            denied(() -> jdbc.execute(denied));
        }
    }

    @Test
    void noPlatformRoleIsASuperuser() {
        List<Map<String, Object>> roles = adminJdbc.queryForList("""
                SELECT rolname FROM pg_roles
                WHERE rolname IN ('app_admin', 'app_read', 'app_write', 'qopt_app', 'qopt_report')
                  AND (rolsuper OR rolcreaterole OR rolcreatedb OR rolbypassrls)""");
        assertThat(roles).isEmpty();
        assertThat(adminJdbc.queryForObject("SELECT count(*) FROM pg_roles WHERE rolname IN"
                + " ('app_admin', 'app_read', 'app_write', 'qopt_app', 'qopt_report')", Integer.class)).isEqualTo(5);
    }

    @Test
    void aTableCreatedByAMigrationGetsTheDefaultRights() {
        adminJdbc.execute("CREATE TABLE it_new_object (id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, note text)");
        try {
            assertThat(privilege("app_read", "it_new_object", "SELECT")).isTrue();
            assertThat(privilege("app_write", "it_new_object", "INSERT")).isTrue();
            assertThat(privilege("app_write", "it_new_object", "UPDATE")).isTrue();
            assertThat(privilege("app_write", "it_new_object", "DELETE")).isTrue();
            assertThat(privilege("app_read", "it_new_object", "INSERT")).isFalse();
            assertThat(privilege("app_write", "it_new_object", "TRUNCATE")).isFalse();
            jdbc.update("INSERT INTO it_new_object (note) VALUES ('sequence usable by the application')");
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
            denied(() -> jdbc.queryForObject("SELECT it_new_function()", Integer.class));
        } finally {
            adminJdbc.execute("DROP FUNCTION it_new_function()");
        }
    }
}
