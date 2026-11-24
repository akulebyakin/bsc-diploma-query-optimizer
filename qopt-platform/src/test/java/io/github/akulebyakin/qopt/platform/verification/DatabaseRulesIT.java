package io.github.akulebyakin.qopt.platform.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Database rules of V10-V12 that {@link DatabaseLogicIT} and {@code DatabasePrivilegesIT} do not reach (issue #117):
 * the migrations from an empty database up to the newest file, the normal path of {@code complete_analysis_run},
 * {@code updated_at}, the fixed recommendation kind, the history row written on creation, the audit trigger's column
 * list, the masking functions on unusual input, the problem list view and the column privileges of the read role.
 * Runs as the application account {@code qopt_app} unless a test says otherwise. Needs Docker.
 */
class DatabaseRulesIT extends AbstractVerificationIT {

    private static void assertSqlState(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String state) {
        assertThatThrownBy(call).rootCause().isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo(state);
    }

    /**
     * An analysis run of the project that finished the given number of hours from now and detected the given problems.
     * Runs lie in the future so that each one is later than the creation time of the problems.
     */
    private long runDetecting(long project, int hoursFromNow, long... problems) {
        long run = jdbc.queryForObject("""
                INSERT INTO analysis_run (project_id, started_at, finished_at, statements, requests,
                    n_plus_one_threshold, full_scan_row_threshold, full_scan_status)
                VALUES (?, now() + make_interval(hours => ?) - interval '1 second', now() + make_interval(hours => ?),
                        2, 1, 10, 10000, 'SKIPPED')
                RETURNING id""", Long.class, project, hoursFromNow, hoursFromNow);
        for (long problem : problems) {
            jdbc.update("""
                    INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls, total_duration_ns,
                                                   share_of_endpoint_time)
                    VALUES (?, ?, ?, 2, 1000, 0.5)""", problem, run, project);
        }
        return run;
    }

    private String status(long problem) {
        return jdbc.queryForObject("SELECT status FROM problem WHERE id = ?", String.class, problem);
    }

    @Test
    void everyMigrationFileIsAppliedFromAnEmptyDatabase() throws Exception {
        // versions named by the files on the class path: SQL scripts and Java migrations (V7_1 -> "7.1")
        Pattern name = Pattern.compile("^V(\\d+(?:_\\d+)*)__[^$]+\\.(sql|class)$");
        Set<String> fileVersions = new TreeSet<>();
        for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath*:db/migration/V*")) {
            Matcher m = name.matcher(r.getFilename());
            if (m.matches()) {
                fileVersions.add(m.group(1).replace('_', '.'));
            }
        }
        Set<String> applied = new TreeSet<>(adminJdbc.queryForList("""
                SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL""", String.class));
        assertThat(fileVersions).as("migration files on the class path").hasSizeGreaterThanOrEqualTo(16);
        assertThat(applied).as("versions applied to the empty test database").isEqualTo(fileVersions);
        assertThat(adminJdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE NOT success", Long.class)).isZero();
        // the repeatable reference data ran after the newest version
        assertThat(adminJdbc.queryForObject("""
                SELECT installed_rank > (SELECT max(installed_rank) FROM flyway_schema_history WHERE version IS NOT NULL)
                FROM flyway_schema_history WHERE version IS NULL AND description = 'reference data'""", Boolean.class))
                .isTrue();
    }

    @Test
    void completeAnalysisRunKeepsFoundProblemsOpenAndMarksMissedOnesNotDetected() throws Exception {
        Ids ids = setUpProject();
        long first = ids.problem();
        long second = jdbc.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id)
                SELECT project_id, repeat('c', 64), 'FULL_SCAN', fingerprint_id FROM problem WHERE id = ?
                RETURNING id""", Long.class, first);

        long both = runDetecting(ids.project(), 1, first, second);
        jdbc.update("CALL complete_analysis_run(?)", both);
        assertThat(List.of(status(first), status(second))).containsExactly("OPEN", "OPEN");

        long onlyFirst = runDetecting(ids.project(), 2, first);
        jdbc.update("CALL complete_analysis_run(?)", onlyFirst);
        assertThat(status(first)).isEqualTo("OPEN");
        assertThat(status(second)).isEqualTo("NOT_DETECTED");
        assertThat(jdbc.queryForObject("SELECT last_detected_at FROM problem WHERE id = ?", Timestamp.class, first))
                .isEqualTo(jdbc.queryForObject("SELECT finished_at FROM analysis_run WHERE id = ?", Timestamp.class,
                        onlyFirst));
        assertThat(jdbc.queryForObject("SELECT last_detected_at FROM problem WHERE id = ?", Timestamp.class, second))
                .as("a missed problem keeps the time it was last found")
                .isEqualTo(jdbc.queryForObject("SELECT finished_at FROM analysis_run WHERE id = ?", Timestamp.class,
                        both));

        // detected again: the problem keeps its id and is open again
        long again = runDetecting(ids.project(), 3, second);
        jdbc.update("CALL complete_analysis_run(?)", again);
        assertThat(List.of(status(first), status(second))).containsExactly("NOT_DETECTED", "OPEN");
    }

    @Test
    void completeAnalysisRunLeavesOtherProjectsAlone() throws Exception {
        Ids ids = setUpProject();
        String other = registerProject("other");
        long otherProject = jdbc.queryForObject("SELECT id FROM project WHERE name = 'other'", Long.class);
        assertThat(other).isNotBlank();
        long empty = runDetecting(otherProject, 2);
        jdbc.update("CALL complete_analysis_run(?)", empty);
        assertThat(status(ids.problem())).isEqualTo("OPEN");
    }

    @Test
    void updatedAtIsSetByTheDatabaseAndNeverMovesBackwards() throws Exception {
        Ids ids = setUpProject();
        Timestamp created = jdbc.queryForObject("SELECT updated_at FROM project WHERE id = ?", Timestamp.class,
                ids.project());
        // a caller that writes an old time does not win
        jdbc.update("UPDATE project SET updated_at = '2000-01-01T00:00:00Z' WHERE id = ?", ids.project());
        Timestamp afterOldValue = jdbc.queryForObject("SELECT updated_at FROM project WHERE id = ?", Timestamp.class,
                ids.project());
        assertThat(afterOldValue).isAfterOrEqualTo(created);
        jdbc.update("UPDATE project SET name = 'petclinic-renamed' WHERE id = ?", ids.project());
        assertThat(jdbc.queryForObject("SELECT updated_at FROM project WHERE id = ?", Timestamp.class, ids.project()))
                .isAfterOrEqualTo(afterOldValue);
    }

    @Test
    void recommendationKindIsFixedButOtherColumnsMayChange() throws Exception {
        Ids ids = setUpProject();
        assertSqlState(() -> jdbc.update("UPDATE recommendation SET kind = 'QUERY_REWRITE' WHERE id = ?",
                ids.recommendation()), "23514");
        // writing the same kind is not a change
        assertThat(jdbc.update("UPDATE recommendation SET kind = 'CREATE_INDEX', summary = 'Index on last_name' "
                + "WHERE id = ?", ids.recommendation())).isOne();
    }

    @Test
    void creatingARecommendationWritesItsFirstHistoryRow() throws Exception {
        Ids ids = setUpProject();
        assertThat(jdbc.queryForList("""
                SELECT old_status, new_status FROM recommendation_status_history WHERE recommendation_id = ?""",
                ids.recommendation()))
                .singleElement()
                .satisfies(row -> assertThat(row).containsEntry("old_status", null)
                        .containsEntry("new_status", "UNVERIFIED"));
    }

    @Test
    void auditListsChangedColumnsAndSkipsUpdatesOfUpdatedAtOnly() throws Exception {
        Ids ids = setUpProject();
        String pk = Long.toString(ids.project());
        String countSql = "SELECT count(*) FROM audit_log WHERE table_name = 'project' AND row_pk = ?";
        long before = jdbc.queryForObject(countSql, Long.class, pk);

        jdbc.update("UPDATE project SET name = name WHERE id = ?", ids.project());   // only updated_at moves
        assertThat(jdbc.queryForObject(countSql, Long.class, pk)).isEqualTo(before);

        jdbc.update("UPDATE project SET name = 'renamed' WHERE id = ?", ids.project());
        assertThat(jdbc.queryForObject(countSql, Long.class, pk)).isEqualTo(before + 1);
        assertThat(jdbc.queryForObject("""
                SELECT array_to_string(changed_columns, ',') FROM audit_log
                WHERE table_name = 'project' AND row_pk = ? AND action = 'UPDATE' ORDER BY id DESC LIMIT 1""",
                String.class, pk)).isEqualTo("name");
    }

    static Stream<Arguments> emails() {
        return Stream.of(
                Arguments.of("anna.petrova@example.org", "a***@example.org"),
                Arguments.of("a@b.c", "a***@b.c"),
                Arguments.of("Upper.Case@Example.ORG", "U***@Example.ORG"),
                Arguments.of("no-at-sign", "n***@"));
    }

    @ParameterizedTest
    @MethodSource("emails")
    void maskEmailKeepsTheFirstLetterAndTheDomain(String email, String masked) {
        assertThat(jdbc.queryForObject("SELECT mask_email(?)", String.class, email)).isEqualTo(masked);
    }

    static Stream<Arguments> names() {
        return Stream.of(
                Arguments.of("Anna Petrova", "A. P."),
                Arguments.of("Anna", "A."),
                Arguments.of("  Anna   Maria \t Petrova  ", "A. M. P."),
                Arguments.of("Łukasz Żak", "Ł. Ż."));
    }

    @ParameterizedTest
    @MethodSource("names")
    void maskFullNameKeepsInitialsOnly(String name, String masked) {
        assertThat(jdbc.queryForObject("SELECT mask_full_name(?)", String.class, name)).isEqualTo(masked);
    }

    @ParameterizedTest
    @NullSource
    void maskingFunctionsReturnNullForNull(String value) {
        assertThat(jdbc.queryForObject("SELECT mask_email(?::text) IS NULL AND mask_full_name(?::text) IS NULL",
                Boolean.class, value, value)).isTrue();
    }

    @Test
    void problemListViewShowsTheLatestRunAndRanksProblemsInsideTheEndpoint() throws Exception {
        Ids ids = setUpProject();
        long second = jdbc.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id, endpoint_id)
                SELECT project_id, repeat('d', 64), 'FULL_SCAN', fingerprint_id, endpoint_id FROM problem WHERE id = ?
                RETURNING id""", Long.class, ids.problem());
        runDetecting(ids.project(), 1, ids.problem(), second);
        long latest = runDetecting(ids.project(), 2, ids.problem());
        jdbc.update("UPDATE problem_detection SET share_of_endpoint_time = 0.9 WHERE analysis_run_id = ?", latest);

        assertThat(jdbc.queryForObject("SELECT last_run_id FROM v_problem_list WHERE problem_id = ?", Long.class,
                ids.problem())).isEqualTo(latest);
        assertThat(jdbc.queryForObject("SELECT rank_in_endpoint FROM v_problem_list WHERE problem_id = ?", Long.class,
                ids.problem())).isOne();
        assertThat(jdbc.queryForObject("SELECT rank_in_endpoint FROM v_problem_list WHERE problem_id = ?", Long.class,
                second)).isEqualTo(2L);
        // a problem never detected by any run is not listed
        long undetected = jdbc.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id)
                SELECT project_id, repeat('e', 64), 'FULL_SCAN', fingerprint_id FROM problem WHERE id = ?
                RETURNING id""", Long.class, ids.problem());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM v_problem_list WHERE problem_id = ?", Long.class,
                undetected)).isZero();
    }

    static Stream<Arguments> userAccountColumns() {
        return Stream.of(
                Arguments.of("id", true),
                Arguments.of("is_active", true),
                Arguments.of("last_login_at", true),
                Arguments.of("email", false),
                Arguments.of("full_name", false),
                Arguments.of("password_hash", false));
    }

    @ParameterizedTest
    @MethodSource("userAccountColumns")
    void readRoleSeesOnlyNonPersonalColumnsOfUserAccount(String column, boolean readable) {
        assertThat(adminJdbc.queryForObject("SELECT has_column_privilege('qopt_report', 'user_account', ?, 'SELECT')",
                Boolean.class, column)).isEqualTo(readable);
        // the application itself needs clear-text rows for the sign-in check
        assertThat(adminJdbc.queryForObject("SELECT has_column_privilege('qopt_app', 'user_account', ?, 'SELECT')",
                Boolean.class, column)).isTrue();
    }
}
