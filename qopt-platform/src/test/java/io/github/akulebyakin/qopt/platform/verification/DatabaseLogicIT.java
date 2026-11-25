package io.github.akulebyakin.qopt.platform.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.worker.maintenance.EndpointStatsRefresh;
import io.github.akulebyakin.qopt.worker.maintenance.EndpointStatsRefresher;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.github.akulebyakin.qopt.platform.security.JdbcUserDetailsService;
import io.github.akulebyakin.qopt.platform.security.PlatformUser;
import io.github.akulebyakin.qopt.platform.security.UserAccountRepository;
import io.github.akulebyakin.qopt.worker.verification.VerificationRepository;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Business rules, views and masking in the database (V10, V11, GitHub issue #48): the trigger cases of
 * {@code docs/database/sql/90_check_constraints.sql} as the application account, verdict -> DONE and VERIFIED with a
 * history row in one transaction, the reason of a decision, masked views and the materialized view refresh.
 * Needs Docker. Passwords are test-only values, not real credentials.
 */
class DatabaseLogicIT extends AbstractVerificationIT {

    @Autowired
    AnalysisRepository analysis;

    @Autowired
    UserAccountRepository users;

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    Environment environment;

    @AfterEach
    void clearUser() {
        SecurityContextHolder.clearContext();
    }

    private static void assertSqlState(ThrowingCallable call, String sqlState) {
        assertThatThrownBy(call).rootCause().isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo(sqlState);
    }

    private long detection(Ids ids) {
        long run = jdbc.queryForObject("""
                INSERT INTO analysis_run (project_id, started_at, finished_at, statements, requests,
                    n_plus_one_threshold, full_scan_row_threshold, full_scan_status)
                VALUES (?, now(), now(), 2, 1, 10, 10000, 'SKIPPED') RETURNING id""", Long.class, ids.project());
        jdbc.update("""
                INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls, total_duration_ns,
                                               share_of_endpoint_time)
                VALUES (?, ?, ?, 2, 1000, 0.5)""", ids.problem(), run, ids.project());
        return run;
    }

    @Test
    void triggerCasesOfTheConstraintScriptAreRejected() throws Exception {
        Ids ids = setUpProject();
        long run = detection(ids);
        // N+1 details for a full-scan problem
        assertSqlState(() -> jdbc.update("""
                INSERT INTO n_plus_one_evidence (problem_id, analysis_run_id, repeat_max, repeat_median,
                                                 affected_requests)
                VALUES (?, ?, 12, 12, 1)""", ids.problem(), run), "23514");
        // the type of a problem never changes
        assertSqlState(() -> jdbc.update("UPDATE problem SET type = 'N_PLUS_ONE' WHERE id = ?", ids.problem()),
                "23514");
        // skip verification: UNVERIFIED -> ACCEPTED
        assertSqlState(() -> jdbc.update("UPDATE recommendation SET status = 'ACCEPTED' WHERE id = ?",
                ids.recommendation()), "23514");
        // VERIFIED without a verdict
        assertSqlState(() -> jdbc.update("UPDATE recommendation SET status = 'VERIFIED' WHERE id = ?",
                ids.recommendation()), "23514");
        // verdict for a verification that is not running (QUEUED)
        long queued = verifications.request(request(ids));
        assertSqlState(() -> jdbc.update("""
                INSERT INTO verification_verdict (verification_run_id, verdict, ratio, ci_lower, ci_upper, welch_df,
                                                  baseline_cv, harmful)
                VALUES (?, 'IMPROVES', 0.5, 0.4, 0.6, 10, 0.01, false)""", queued), "23514");
        // measurement added after the run finished
        verifications.claimNext();
        verifications.storeResult(queued, replayLikeResult(), null);
        assertSqlState(() -> jdbc.update("""
                INSERT INTO verification_measurement (verification_run_id, sequence_no, variant, is_warmup,
                                                      duration_ns, statement_count)
                VALUES (?, 999, 'AFTER', false, 1000, 1)""", queued), "23514");
        // a stored verdict is evidence: the application cannot edit it
        assertSqlState(() -> jdbc.update("UPDATE verification_verdict SET ci_upper = ratio / 2"), "42501");
    }

    @Test
    void storingAVerdictFinishesTheJobAndVerifiesTheRecommendationInOneTransaction() throws Exception {
        Ids ids = setUpProject();
        long userId = users.create("anna.petrova@example.org", "Anna Petrova", encoder.encode("test-only-pw"),
                List.of(PlatformRole.TECH_LEAD));
        PlatformUser anna = (PlatformUser) new JdbcUserDetailsService(users).loadUserByUsername("anna.petrova@example.org");
        long id = verifications.request(request(ids));
        verifications.claimNext();

        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(anna, null, anna.getAuthorities()));
        new TransactionTemplate(transactionManager).executeWithoutResult(
                s -> verifications.storeResult(id, replayLikeResult(), null));

        assertThat(jdbc.queryForObject("SELECT status FROM verification_run WHERE id = ?", String.class, id))
                .isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT status FROM recommendation WHERE id = ?", String.class,
                ids.recommendation())).isEqualTo("VERIFIED");
        List<Map<String, Object>> history = jdbc.queryForList("""
                SELECT h.old_status, h.changed_by_user_id, h.changed_at = v.finished_at AS same_transaction
                FROM recommendation_status_history h JOIN verification_run v ON v.recommendation_id = h.recommendation_id
                WHERE h.recommendation_id = ? AND h.new_status = 'VERIFIED'""", ids.recommendation());
        assertThat(history).hasSize(1);
        assertThat(history.get(0)).containsEntry("old_status", "UNVERIFIED").containsEntry("changed_by_user_id", userId)
                .containsEntry("same_transaction", true);

        // the tech lead accepts it, with a reason
        new TransactionTemplate(transactionManager).executeWithoutResult(s -> analysis.changeRecommendationStatus(
                ids.recommendation(), "ACCEPTED", "speedup 2.5x, interval above 2"));
        assertThat(jdbc.queryForMap("""
                SELECT changed_by_user_id, reason FROM recommendation_status_history
                WHERE recommendation_id = ? AND new_status = 'ACCEPTED'""", ids.recommendation()))
                .containsEntry("changed_by_user_id", userId).containsEntry("reason", "speedup 2.5x, interval above 2");
        // audit trail of the verification job, written by the SECURITY DEFINER trigger
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_log WHERE table_name = 'verification_run' AND row_pk = ?""",
                Integer.class, Long.toString(id))).isGreaterThanOrEqualTo(3);
    }

    @Test
    void verificationSummaryViewHasTheMediansOfTheRawRuns() throws Exception {
        Ids ids = setUpProject();
        long id = verifications.request(request(ids));
        verifications.claimNext();
        var result = replayLikeResult();
        verifications.storeResult(id, result, null);
        VerificationRepository.Summary summary = verifications.summary(id).orElseThrow();
        assertThat(summary.beforeRuns()).isEqualTo(10L);
        assertThat(summary.beforeMedianNanos()).isEqualTo(median(result.wallNanos(
                io.github.akulebyakin.qopt.replay.measure.Variant.BEFORE)));
        assertThat(summary.afterMedianNanos()).isEqualTo(median(result.wallNanos(
                io.github.akulebyakin.qopt.replay.measure.Variant.AFTER)));
        assertThat(summary.verdict()).isEqualTo(result.verdict().verdict().name());
        assertThat(summary.speedup()).isCloseTo(result.verdict().speedup(), org.assertj.core.data.Offset.offset(1e-12));
    }

    @Test
    void maskedUserViewHidesEmailAndName() {
        users.create("anna.petrova@example.org", "Anna Petrova", encoder.encode("test-only-pw"), List.of());
        assertThat(jdbc.queryForMap("""
                SELECT email_masked, full_name_masked FROM v_user_account_masked WHERE email_masked LIKE 'a***@%'"""))
                .containsEntry("email_masked", "a***@example.org").containsEntry("full_name_masked", "A. P.");
    }

    @Test
    void completeAnalysisRunRefusesAnUnknownRun() {
        assertSqlState(() -> jdbc.update("CALL complete_analysis_run(?)", 999_999L), "P0002");
    }

    @Test
    void materializedViewIsRefreshedByItsOwner() throws Exception {
        setUpProject();
        // the application account may not refresh it; the job connects as app_admin
        assertSqlState(() -> jdbc.execute("REFRESH MATERIALIZED VIEW mv_endpoint_daily_stats"), "42501");
        EndpointStatsRefresher refresher = new EndpointStatsRefresher(new EndpointStatsRefresh(environment));
        refresher.refresh();   // first refresh (created WITH NO DATA), then a concurrent one
        refresher.refresh();
        assertThat(jdbc.queryForObject("SELECT sum(statements) FROM mv_endpoint_daily_stats", Long.class))
                .isEqualTo(jdbc.queryForObject("SELECT count(*) FROM statement_event", Long.class));
    }
}
