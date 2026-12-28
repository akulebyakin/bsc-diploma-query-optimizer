package io.github.akulebyakin.qopt.migrate.database;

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

import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Database rules of V10 to V12 that {@link ConstraintsIT} and {@link DatabasePrivilegesIT} do not reach (issue #117):
 * the migrations from an empty database up to the newest file, the normal path of {@code complete_analysis_run},
 * {@code updated_at}, the fixed recommendation kind, the history row written on creation, the audit trigger's column
 * list, the masking functions on unusual input, the masked user view, the problem list view and the column
 * privileges of the read role. Moved from the retired qopt-platform ({@code DatabaseRulesIT} and part of
 * {@code DatabaseLogicIT}) in step B11. Rows are written by the service that writes them in production; rules that
 * hold for every role are checked as the owner. Needs Docker.
 */
class DatabaseRulesIT extends AbstractMigratedDatabaseIT {

    record Ids(long project, long problem, long recommendation) {
    }

    private static void assertSqlState(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String state) {
        assertThatThrownBy(call).rootCause().isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo(state);
    }

    /**
     * A project (registered by qopt-api) with one stored statement (qopt-ingest) and one full-scan problem with a
     * CREATE_INDEX recommendation (the analysis of qopt-worker).
     */
    private static Ids setUpProject(String name) {
        insertProject(name);
        long project = apiJdbc.queryForObject("SELECT id FROM project WHERE name = ?", Long.class, name);
        long batch = ingestJdbc.queryForObject("""
                INSERT INTO ingest_batch (project_id, sent_at, protocol_version, app_name, collector_version,
                                          dropped_events, statement_count)
                VALUES (?, now(), 1, 'petclinic', '0.1.0', 0, 1) RETURNING id""", Long.class, project);
        long endpoint = ingestJdbc.queryForObject("""
                INSERT INTO endpoint (project_id, name) VALUES (?, 'GET /owners') RETURNING id""", Long.class, project);
        long fingerprint = ingestJdbc.queryForObject("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
                VALUES (?, repeat('f', 64), 'select * from owners where last_name like ?') RETURNING id""",
                Long.class, project);
        long text = ingestJdbc.queryForObject("""
                INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                VALUES (?, repeat('e', 64), 'select * from owners where last_name like ?', ?) RETURNING id""",
                Long.class, project, fingerprint);
        ingestJdbc.update("""
                INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, started_at,
                                             duration_ns, success)
                VALUES (?, ?, ?, ?, now(), 1000, true)""", project, batch, text, endpoint);
        long problem = workerJdbc.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id, endpoint_id)
                VALUES (?, repeat('a', 64), 'FULL_SCAN', ?, ?) RETURNING id""", Long.class, project, fingerprint,
                endpoint);
        long recommendation = workerJdbc.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, before_sql)
                VALUES (?, ?, repeat('b', 64), 'CREATE_INDEX', 'Index owners.last_name',
                        'select * from owners where last_name like ?') RETURNING id""",
                Long.class, project, problem);
        return new Ids(project, problem, recommendation);
    }

    /**
     * An analysis run of the project (written by the worker) that finished the given number of hours from now and
     * detected the given problems. Runs lie in the future so that each one is later than the creation of the problems.
     */
    private static long runDetecting(long project, int hoursFromNow, long... problems) {
        long run = workerJdbc.queryForObject("""
                INSERT INTO analysis_run (project_id, started_at, finished_at, statements, requests,
                    n_plus_one_threshold, full_scan_row_threshold, full_scan_status)
                VALUES (?, now() + make_interval(hours => ?) - interval '1 second', now() + make_interval(hours => ?),
                        2, 1, 10, 10000, 'SKIPPED')
                RETURNING id""", Long.class, project, hoursFromNow, hoursFromNow);
        for (long problem : problems) {
            workerJdbc.update("""
                    INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls, total_duration_ns,
                                                   share_of_endpoint_time)
                    VALUES (?, ?, ?, 2, 1000, 0.5)""", problem, run, project);
        }
        return run;
    }

    private static String status(long problem) {
        return adminJdbc.queryForObject("SELECT status FROM problem WHERE id = ?", String.class, problem);
    }

    private static Timestamp timestamp(String sql, long id) {
        return adminJdbc.queryForObject(sql, Timestamp.class, id);
    }

    /** The same names as {@code EndpointKindTest} in qopt-service-commons (ADR 0086). */
    @Test
    void endpointKindIsComputedFromTheName() {
        long project = setUpProject("endpoint-kind").project();
        ingestJdbc.batchUpdate("INSERT INTO endpoint (project_id, name) VALUES (?, ?)", Stream.of("GET /pets",
                "[unmatched]", "ACTIVITY OrderWorkflow/Ship", "JOB InvoiceJob.send", "KAFKA A.b", "RABBIT A.b",
                "JMS A.b", "ASYNC A.b", "OTHER ReportThread.run", "OTHER /owners", "OTHER [unmatched]")
                .map(name -> new Object[] {project, name}).toList());

        assertThat(apiJdbc.queryForList("SELECT name || '=' || kind FROM endpoint WHERE project_id = ?", String.class,
                project)).containsExactlyInAnyOrder("GET /owners=HTTP", "GET /pets=HTTP", "[unmatched]=HTTP",
                "ACTIVITY OrderWorkflow/Ship=ACTIVITY", "JOB InvoiceJob.send=JOB", "KAFKA A.b=LISTENER",
                "RABBIT A.b=LISTENER", "JMS A.b=LISTENER", "ASYNC A.b=ASYNC", "OTHER ReportThread.run=OTHER",
                "OTHER /owners=HTTP", "OTHER [unmatched]=HTTP");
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
        assertThat(fileVersions).as("migration files on the class path").hasSizeGreaterThanOrEqualTo(20);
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
    void completeAnalysisRunKeepsFoundProblemsOpenAndMarksMissedOnesNotDetected() {
        Ids ids = setUpProject("petclinic");
        long first = ids.problem();
        long second = workerJdbc.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id)
                SELECT project_id, repeat('c', 64), 'FULL_SCAN', fingerprint_id FROM problem WHERE id = ?
                RETURNING id""", Long.class, first);

        long both = runDetecting(ids.project(), 1, first, second);
        workerJdbc.update("CALL complete_analysis_run(?)", both);
        assertThat(List.of(status(first), status(second))).containsExactly("OPEN", "OPEN");

        long onlyFirst = runDetecting(ids.project(), 2, first);
        workerJdbc.update("CALL complete_analysis_run(?)", onlyFirst);
        assertThat(status(first)).isEqualTo("OPEN");
        assertThat(status(second)).isEqualTo("NOT_DETECTED");
        String lastDetected = "SELECT last_detected_at FROM problem WHERE id = ?";
        String finished = "SELECT finished_at FROM analysis_run WHERE id = ?";
        assertThat(timestamp(lastDetected, first)).isEqualTo(timestamp(finished, onlyFirst));
        assertThat(timestamp(lastDetected, second)).as("a missed problem keeps the time it was last found")
                .isEqualTo(timestamp(finished, both));

        // detected again: the problem keeps its id and is open again
        long again = runDetecting(ids.project(), 3, second);
        workerJdbc.update("CALL complete_analysis_run(?)", again);
        assertThat(List.of(status(first), status(second))).containsExactly("NOT_DETECTED", "OPEN");
    }

    @Test
    void aProblemMarkedWontFixStaysSoWhetherARunFindsItOrNot() {
        Ids ids = setUpProject("petclinic");
        long problem = ids.problem();
        apiJdbc.update("UPDATE problem SET status = 'WONT_FIX', wont_fix_reason = 'Runs once a year', "
                + "wont_fix_at = now() WHERE id = ?", problem);

        long found = runDetecting(ids.project(), 1, problem);
        workerJdbc.update("CALL complete_analysis_run(?)", found);
        assertThat(status(problem)).isEqualTo("WONT_FIX");
        assertThat(timestamp("SELECT last_detected_at FROM problem WHERE id = ?", problem))
                .isEqualTo(timestamp("SELECT finished_at FROM analysis_run WHERE id = ?", found));

        workerJdbc.update("CALL complete_analysis_run(?)", runDetecting(ids.project(), 2));
        assertThat(status(problem)).isEqualTo("WONT_FIX");
        // one row for the mark, none for the runs
        assertThat(adminJdbc.queryForList("SELECT array_to_string(changed_columns, ',') FROM audit_log "
                + "WHERE table_name = 'problem' AND row_pk = ?", String.class, String.valueOf(problem)))
                .containsExactly("status,wont_fix_at,wont_fix_reason");
    }

    @Test
    void theStatusWontFixAndItsReasonGoTogether() {
        long problem = setUpProject("petclinic").problem();
        assertThatThrownBy(() -> apiJdbc.update("UPDATE problem SET status = 'WONT_FIX' WHERE id = ?", problem))
                .hasMessageContaining("problem_wont_fix_ck");
        assertThatThrownBy(() -> apiJdbc.update("UPDATE problem SET wont_fix_reason = 'No status' WHERE id = ?",
                problem)).hasMessageContaining("problem_wont_fix_ck");
    }

    @Test
    void completeAnalysisRunLeavesOtherProjectsAlone() {
        Ids ids = setUpProject("petclinic");
        insertProject("other");
        long otherProject = apiJdbc.queryForObject("SELECT id FROM project WHERE name = 'other'", Long.class);
        long empty = runDetecting(otherProject, 2);
        workerJdbc.update("CALL complete_analysis_run(?)", empty);
        assertThat(status(ids.problem())).isEqualTo("OPEN");
    }

    @Test
    void updatedAtIsSetByTheDatabaseAndNeverMovesBackwards() {
        Ids ids = setUpProject("petclinic");
        String updatedAt = "SELECT updated_at FROM project WHERE id = ?";
        Timestamp created = timestamp(updatedAt, ids.project());
        // a caller that writes an old time does not win
        adminJdbc.update("UPDATE project SET updated_at = '2000-01-01T00:00:00Z' WHERE id = ?", ids.project());
        Timestamp afterOldValue = timestamp(updatedAt, ids.project());
        assertThat(afterOldValue).isAfterOrEqualTo(created);
        apiJdbc.update("UPDATE project SET name = 'petclinic-renamed' WHERE id = ?", ids.project());
        assertThat(timestamp(updatedAt, ids.project())).isAfterOrEqualTo(afterOldValue);
    }

    @Test
    void recommendationKindIsFixedButOtherColumnsMayChange() {
        Ids ids = setUpProject("petclinic");
        // a rule of the table, so it holds even for the owner
        assertSqlState(() -> adminJdbc.update("UPDATE recommendation SET kind = 'QUERY_REWRITE' WHERE id = ?",
                ids.recommendation()), "23514");
        // writing the same kind is not a change
        assertThat(adminJdbc.update("UPDATE recommendation SET kind = 'CREATE_INDEX', summary = 'Index on last_name' "
                + "WHERE id = ?", ids.recommendation())).isOne();
        // the analysis updates its recommendations across runs, but only the columns of its upsert (V20, ADR 0034)
        assertThat(workerJdbc.update("UPDATE recommendation SET summary = 'Index on last_name' WHERE id = ?",
                ids.recommendation())).isOne();
        assertSqlState(() -> workerJdbc.update("UPDATE recommendation SET kind = 'CREATE_INDEX' WHERE id = ?",
                ids.recommendation()), "42501");
    }

    @Test
    void creatingARecommendationWritesItsFirstHistoryRow() {
        Ids ids = setUpProject("petclinic");
        assertThat(adminJdbc.queryForList("""
                SELECT old_status, new_status FROM recommendation_status_history WHERE recommendation_id = ?""",
                ids.recommendation()))
                .singleElement()
                .satisfies(row -> assertThat(row).containsEntry("old_status", null)
                        .containsEntry("new_status", "UNVERIFIED"));
    }

    /**
     * State-transition test of the recommendation life cycle (docs/database {@code recommendation_status_transition},
     * UX spec 3.6): every change between two different statuses, 12 pairs. The start status is set with the check
     * trigger off (as the owner, like {@code IndexRecommendationMergeMigrationIT}); the change under test runs with it
     * on. "allowed": the row changes and a history row is written; "refused": not in the table; "guard": allowed by
     * the table, but VERIFIED needs a finished verification with a verdict, which this row has not (the path with a
     * verdict is {@code VerificationWorkflowIT}).
     */
    @ParameterizedTest(name = "{0} -> {1}: {2}")
    @CsvSource({
        "UNVERIFIED, VERIFIED,   guard", "UNVERIFIED, ACCEPTED,   refused", "UNVERIFIED, REJECTED,   allowed",
        "VERIFIED,   UNVERIFIED, refused", "VERIFIED,   ACCEPTED,   allowed", "VERIFIED,   REJECTED,   allowed",
        "ACCEPTED,   UNVERIFIED, refused", "ACCEPTED,   VERIFIED,   guard", "ACCEPTED,   REJECTED,   refused",
        "REJECTED,   UNVERIFIED, allowed", "REJECTED,   VERIFIED,   refused", "REJECTED,   ACCEPTED,   refused"})
    void recommendationStatusFollowsOnlyTheAllowedTransitions(String from, String to, String outcome) {
        long id = setUpProject("petclinic").recommendation();
        adminJdbc.execute("ALTER TABLE recommendation DISABLE TRIGGER recommendation_status_check");
        try {
            adminJdbc.update("UPDATE recommendation SET status = ? WHERE id = ?", from, id);
        } finally {
            adminJdbc.execute("ALTER TABLE recommendation ENABLE TRIGGER recommendation_status_check");
        }
        String history = "SELECT count(*) FROM recommendation_status_history WHERE recommendation_id = ? "
                + "AND old_status = ? AND new_status = ?";

        if ("allowed".equals(outcome)) {
            assertThat(adminJdbc.update("UPDATE recommendation SET status = ? WHERE id = ?", to, id)).isOne();
            assertThat(adminJdbc.queryForObject(history, Long.class, id, from, to)).isOne();
        } else {
            assertThatThrownBy(() -> adminJdbc.update("UPDATE recommendation SET status = ? WHERE id = ?", to, id))
                    .rootCause().isInstanceOf(SQLException.class)
                    .hasMessageContaining("refused".equals(outcome) ? "is not allowed"
                            : "VERIFIED requires a finished verification with a verdict")
                    .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("23514");
            assertThat(adminJdbc.queryForObject("SELECT status FROM recommendation WHERE id = ?", String.class, id))
                    .isEqualTo(from);
            assertThat(adminJdbc.queryForObject(history, Long.class, id, from, to)).isZero();
        }
    }

    @Test
    void auditListsChangedColumnsAndSkipsUpdatesOfUpdatedAtOnly() {
        Ids ids = setUpProject("petclinic");
        String pk = Long.toString(ids.project());
        String countSql = "SELECT count(*) FROM audit_log WHERE table_name = 'project' AND row_pk = ?";
        long before = adminJdbc.queryForObject(countSql, Long.class, pk);

        apiJdbc.update("UPDATE project SET name = name WHERE id = ?", ids.project());   // only updated_at moves
        assertThat(adminJdbc.queryForObject(countSql, Long.class, pk)).isEqualTo(before);

        apiJdbc.update("UPDATE project SET name = 'renamed' WHERE id = ?", ids.project());
        assertThat(adminJdbc.queryForObject(countSql, Long.class, pk)).isEqualTo(before + 1);
        assertThat(adminJdbc.queryForObject("""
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
        assertThat(apiJdbc.queryForObject("SELECT mask_email(?)", String.class, email)).isEqualTo(masked);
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
        assertThat(apiJdbc.queryForObject("SELECT mask_full_name(?)", String.class, name)).isEqualTo(masked);
    }

    @ParameterizedTest
    @NullSource
    void maskingFunctionsReturnNullForNull(String value) {
        assertThat(apiJdbc.queryForObject("SELECT mask_email(?::text) IS NULL AND mask_full_name(?::text) IS NULL",
                Boolean.class, value, value)).isTrue();
    }

    @Test
    void maskedUserViewHidesEmailAndName() {
        apiJdbc.update("INSERT INTO user_account (email, full_name) VALUES ('anna.petrova@example.org', 'Anna Petrova')");
        assertThat(apiJdbc.queryForMap("""
                SELECT email_masked, full_name_masked FROM v_user_account_masked WHERE email_masked LIKE 'a***@%'"""))
                .containsEntry("email_masked", "a***@example.org").containsEntry("full_name_masked", "A. P.");
    }

    @Test
    void problemListViewShowsTheLatestRunAndRanksProblemsInsideTheEndpoint() {
        Ids ids = setUpProject("petclinic");
        long second = workerJdbc.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id, endpoint_id)
                SELECT project_id, repeat('d', 64), 'FULL_SCAN', fingerprint_id, endpoint_id FROM problem WHERE id = ?
                RETURNING id""", Long.class, ids.problem());
        runDetecting(ids.project(), 1, ids.problem(), second);
        long latest = runDetecting(ids.project(), 2, ids.problem());
        // a fixture change outside what any service may do (detections are insert-only for the worker)
        adminJdbc.update("UPDATE problem_detection SET share_of_endpoint_time = 0.9 WHERE analysis_run_id = ?",
                latest);

        String column = "SELECT %s FROM v_problem_list WHERE problem_id = ?";
        assertThat(apiJdbc.queryForObject(column.formatted("last_run_id"), Long.class, ids.problem()))
                .isEqualTo(latest);
        assertThat(apiJdbc.queryForObject(column.formatted("rank_in_endpoint"), Long.class, ids.problem())).isOne();
        assertThat(apiJdbc.queryForObject(column.formatted("rank_in_endpoint"), Long.class, second)).isEqualTo(2L);
        // a problem never detected by any run is not listed
        long undetected = workerJdbc.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id)
                SELECT project_id, repeat('e', 64), 'FULL_SCAN', fingerprint_id FROM problem WHERE id = ?
                RETURNING id""", Long.class, ids.problem());
        assertThat(apiJdbc.queryForObject(column.formatted("count(*)"), Long.class, undetected)).isZero();
    }

    @Test
    void findingsOfOneQueryShareTheLeadAndAnUnknownShareRanksLast() {
        Ids ids = setUpProject("petclinic-lead");
        String copy = """
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id, endpoint_id)
                SELECT project_id, repeat(?, 64), ?, fingerprint_id, CASE WHEN ? THEN endpoint_id END
                  FROM problem WHERE id = ? RETURNING id""";
        long pagination = workerJdbc.queryForObject(copy, Long.class, "1", "IN_MEMORY_PAGINATION", true, ids.problem());
        long eager = workerJdbc.queryForObject(copy, Long.class, "2", "EAGER_FETCH", false, ids.problem());
        long run = runDetecting(ids.project(), 1, ids.problem());
        String detection = """
                INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls, total_duration_ns,
                                               share_of_endpoint_time) VALUES (?, ?, ?, 1, 1, NULL)""";
        workerJdbc.update(detection, pagination, run, ids.project());
        workerJdbc.update(detection, eager, run, ids.project());
        workerJdbc.update("""
                INSERT INTO problem_fact (problem_id, analysis_run_id, position, name, label, value)
                VALUES (?, ?, 1, 'association', 'Association', 'Pet.owner'), (?, ?, 2, 'table', 'Table', 'owners')""",
                eager, run, eager, run);

        String column = "SELECT %s FROM v_problem_list WHERE problem_id = ?";
        for (long problem : new long[] {ids.problem(), pagination}) {
            assertThat(apiJdbc.queryForObject(column.formatted("lead_problem_id"), Long.class, problem))
                    .as("the pagination causes the scan").isEqualTo(pagination);
        }
        assertThat(apiJdbc.queryForObject(column.formatted("lead_problem_id"), Long.class, eager)).isEqualTo(eager);
        assertThat(apiJdbc.queryForObject(column.formatted("subject"), String.class, eager)).isEqualTo("Pet.owner");
        assertThat(apiJdbc.queryForObject(column.formatted("rank_in_endpoint"), Long.class, pagination))
                .as("not measured ranks after 50%").isEqualTo(2L);
    }

    @Test
    void findingsThatOneMissingIndexExplainsShareTheLeadOfItsMainProblem() {
        Ids ids = setUpProject("petclinic-one-index");
        long project = ids.project();
        long endpoint = ingestJdbc.queryForObject(
                "INSERT INTO endpoint (project_id, name) VALUES (?, 'GET /visits') RETURNING id", Long.class, project);
        long fingerprint = ingestJdbc.queryForObject("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
                VALUES (?, repeat('d', 64), 'select count(*) from owners') RETURNING id""", Long.class, project);
        String insert = """
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id, endpoint_id)
                VALUES (?, repeat(?, 64), ?, ?, ?) RETURNING id""";
        long count = workerJdbc.queryForObject(insert, Long.class, project, "1", "PAGE_COUNT_SCAN", fingerprint,
                endpoint);
        long countScan = workerJdbc.queryForObject(insert, Long.class, project, "2", "FULL_SCAN", fingerprint,
                endpoint);
        long wrongIndex = workerJdbc.queryForObject(insert, Long.class, project, "3", "DUPLICATE_INDEX", fingerprint,
                null);
        long mainQuery = apiJdbc.queryForObject("SELECT fingerprint_id FROM problem WHERE id = ?", Long.class,
                ids.problem());
        long unbounded = workerJdbc.queryForObject(insert, Long.class, project, "4", "UNBOUNDED_RESULT", mainQuery,
                endpoint);
        long unboundedScan = workerJdbc.queryForObject(insert, Long.class, project, "5", "FULL_SCAN", mainQuery,
                endpoint);
        for (long linked : new long[] {countScan, wrongIndex, unboundedScan}) {
            workerJdbc.update("INSERT INTO recommendation_problem (recommendation_id, problem_id, project_id)"
                    + " VALUES (?, ?, ?)", ids.recommendation(), linked, project);
        }
        runDetecting(project, 1, ids.problem(), count, countScan, wrongIndex, unbounded, unboundedScan);

        String lead = "SELECT lead_problem_id FROM v_problem_list WHERE problem_id = ?";
        for (long problem : new long[] {ids.problem(), count, countScan, wrongIndex}) {
            assertThat(apiJdbc.queryForObject(lead, Long.class, problem)).isEqualTo(ids.problem());
        }
        for (long problem : new long[] {unbounded, unboundedScan}) {
            assertThat(apiJdbc.queryForObject(lead, Long.class, problem))
                    .as("an index does not bound a result").isEqualTo(unbounded);
        }
        assertThat(apiJdbc.queryForObject("""
                SELECT count(*) FROM v_problem_list v JOIN v_problem_list l ON l.problem_id = v.lead_problem_id
                WHERE l.lead_problem_id <> l.problem_id""", Long.class)).as("a lead leads itself").isZero();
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
        // qopt-api reads clear-text e-mail and name (sign-in link, user administration), never the password hash
        assertThat(adminJdbc.queryForObject("SELECT has_column_privilege('qopt_api', 'user_account', ?, 'SELECT')",
                Boolean.class, column)).isEqualTo(!"password_hash".equals(column));
    }
}
