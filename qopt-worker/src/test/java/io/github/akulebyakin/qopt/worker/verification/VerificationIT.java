package io.github.akulebyakin.qopt.worker.verification;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.measure.Variant;
import io.github.akulebyakin.qopt.verdict.VerdictResult;

import org.junit.jupiter.api.Test;

/**
 * Snapshots and verification results (V9, GitHub issue #47): one active job per recommendation, claiming with
 * {@code SKIP LOCKED}, and a replay result that round-trips through the database. Needs Docker.
 */
class VerificationIT extends AbstractVerificationIT {

    @Test
    void secondConcurrentRequestForTheSameRecommendationIsReportedAsAlreadyRunning() throws Exception {
        Ids ids = setUpProject();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Object> outcomes = new ArrayList<>();
        try {
            Callable<Object> attempt = () -> {
                try {
                    return requests().request(request(ids));
                } catch (VerificationAlreadyActiveException e) {
                    return e;
                }
            };
            for (Future<Object> f : pool.invokeAll(List.of(attempt, attempt))) {
                outcomes.add(f.get());
            }
        } finally {
            pool.shutdown();
        }
        assertThat(outcomes).filteredOn(Long.class::isInstance).hasSize(1);
        List<Object> rejected = outcomes.stream().filter(VerificationAlreadyActiveException.class::isInstance).toList();
        assertThat(rejected).hasSize(1);
        VerificationAlreadyActiveException e = (VerificationAlreadyActiveException) rejected.get(0);
        assertThat(e).hasMessageContaining("already running");
        assertThat(e).rootCause().isInstanceOf(SQLException.class)
                .extracting(c -> ((SQLException) c).getSQLState()).isEqualTo("23505");
        assertThat(count("verification_run")).isEqualTo(1);
    }

    @Test
    void finishedJobAllowsANewRequestAndFailedOrRefusedJobsKeepTheirReason() throws Exception {
        Ids ids = setUpProject();
        long first = requests().request(request(ids));
        verifications.refuse(first, "no snapshot copy available");
        long second = requests().request(request(ids));
        assertThat(verifications.claimNext()).map(VerificationRepository.Claimed::id).contains(second);
        verifications.fail(second, "container did not start");
        assertThat(verifications.find(first).orElseThrow().status()).isEqualTo("REFUSED");
        assertThat(verifications.find(second).orElseThrow().failureReason()).isEqualTo("container did not start");
        assertThat(verifications.claimNext()).isEmpty();
    }

    @Test
    void workersClaimTheOldestQueuedJobAndNeverTheSameOne() throws Exception {
        Ids ids = setUpProject();
        long otherRecommendation = jdbc.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, before_sql)
                SELECT project_id, problem_id, repeat('d', 64), kind, 'second', before_sql FROM recommendation
                RETURNING id""", Long.class);
        long older = requests().request(request(ids));
        long newer = requests().request(new VerificationRepository.Request(ids.project(), otherRecommendation,
                ids.snapshot(), null, 10, 3, 1, 1));
        Optional<VerificationRepository.Claimed> a = verifications.claimNext();
        Optional<VerificationRepository.Claimed> b = verifications.claimNext();
        assertThat(a).map(VerificationRepository.Claimed::id).contains(older);
        assertThat(b).map(VerificationRepository.Claimed::id).contains(newer);
        assertThat(jdbc.queryForList("SELECT status FROM verification_run", String.class)).containsOnly("RUNNING");
    }

    @Test
    void replayResultRoundTripsAndMediansMatchTheJavaComputation() throws Exception {
        Ids ids = setUpProject();
        long id = requests().request(request(ids));
        assertThat(verifications.claimNext()).map(VerificationRepository.Claimed::id).contains(id);
        VerificationResult result = VerificationResults.improves();

        verifications.storeResult(id, result, null);

        VerificationRepository.StoredVerification stored = verifications.find(id).orElseThrow();
        assertThat(stored.status()).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT status FROM recommendation WHERE id = ?", String.class,
                ids.recommendation())).isEqualTo("VERIFIED");
        // verdict, DONE and VERIFIED with its history row in one transaction (V10 triggers; moved from qopt-platform
        // DatabaseLogicIT in step B11)
        assertThat(adminJdbc.queryForList("""
                SELECT h.old_status, h.changed_at = v.finished_at AS same_transaction
                FROM recommendation_status_history h JOIN verification_run v ON v.recommendation_id = h.recommendation_id
                WHERE h.recommendation_id = ? AND h.new_status = 'VERIFIED'""", ids.recommendation()))
                .singleElement()
                .satisfies(row -> assertThat(row).containsEntry("old_status", "UNVERIFIED")
                        .containsEntry("same_transaction", true));
        assertThat(stored.imageDigest()).isEqualTo(DIGEST);
        assertThat(stored.repetitions()).isEqualTo(10);
        assertThat(stored.warmupRuns()).isEqualTo(3);
        assertThat(stored.orderSeed()).isEqualTo(MeasurementConfig.DEFAULT_ORDER_SEED);
        assertThat(stored.latencyMs()).isEqualByComparingTo("0.500");
        assertThat(stored.cpuLimit()).isEqualByComparingTo("2.00");
        assertThat(stored.memoryLimitMb()).isEqualTo(2048);
        assertThat(stored.measurements()).hasSize(result.runs().size());
        assertThat(stored.measurements().get(0).sequenceNo()).isEqualTo(1);
        assertThat(stored.measurements()).extracting(VerificationRepository.Measurement::durationNanos)
                .containsExactlyElementsOf(result.runs().stream().map(r -> r.sample().wallNanos()).toList());
        VerdictResult v = result.verdict();
        assertThat(stored.verdict()).isEqualTo(new VerificationRepository.StoredVerdict(v.verdict().name(),
                v.ratio(), v.ciLower(), v.ciUpper(), v.welchDf(), v.baselineCv(), v.harmful(),
                v.bootstrap().lower(), v.bootstrap().upper()));
        assertThat(json.readTree(stored.evidenceJson()).at("/serverSettings/jit").asString()).isEqualTo("off");
        assertThat(json.readTree(stored.evidenceJson()).at("/repetitionsPerRun").asInt()).isEqualTo(4);
        assertThat(json.readTree(stored.evidenceJson()).at("/beforeQueries/0/nanos").asLong()).isEqualTo(25_000_000);
        assertThat(json.readTree(stored.evidenceJson()).at("/afterQueries/0/label").asString()).isEqualTo("statement 1");
        // the values used where the collector records none (ADR 0005 amendment, defect E2E-2)
        var synthesis = json.readTree(stored.evidenceJson()).at("/synthesis");
        assertThat(List.of(synthesis.at("/rowLimit").asInt(), synthesis.at("/rowOffset").asInt(),
                synthesis.at("/arrayElements").asInt())).containsExactly(result.evidence().synthesis().rowLimit(),
                result.evidence().synthesis().rowOffset(), result.evidence().synthesis().arrayElements());

        // medians from v_verification_summary (V11): measured runs only, percentile_cont(0.5), per request (V32)
        int requestsPerRun = result.evidence().repetitions();
        VerificationRepository.Summary summary = requests().summary(id).orElseThrow();
        assertThat(summary.beforeMedianNanos()).isEqualTo(median(result.wallNanos(Variant.BEFORE)) / requestsPerRun);
        assertThat(summary.afterMedianNanos()).isEqualTo(median(result.wallNanos(Variant.AFTER)) / requestsPerRun);
    }

    @Test
    void eventClaimTakesOnlyItsQueuedJobOnce() {
        Ids ids = setUpProject();
        long id = requests().request(request(ids));

        assertThat(verifications.claim(id)).map(VerificationRepository.Claimed::id).contains(id);
        assertThat(verifications.claim(id)).as("a duplicate event finds the job RUNNING").isEmpty();
        assertThat(verifications.claim(id + 1000)).as("unknown job").isEmpty();
        assertThat(fixtures.status(id)).isEqualTo("RUNNING");
    }

    @Test
    void sweepLeavesYoungJobsToTheirEventAndCountsTheQueue() {
        Ids ids = setUpProject();
        long id = requests().request(request(ids));
        assertThat(verifications.queueDepth()).isEqualTo(1);

        assertThat(verifications.claimNext(java.time.Duration.ofMinutes(5))).isEmpty();
        adminJdbc.update("UPDATE verification_run SET requested_at = now() - interval '10 minutes' WHERE id = ?", id);
        assertThat(verifications.claimNext(java.time.Duration.ofMinutes(5)))
                .map(VerificationRepository.Claimed::id).contains(id);
        assertThat(verifications.queueDepth()).isZero();
    }

    @Test
    void progressIsStoredOnlyWhileTheJobRunsAndIsNotAudited() {
        Ids ids = setUpProject();
        long id = requests().request(request(ids));
        verifications.storeProgress(id, 2, null);
        assertThat(progress(id)).as("still queued").isEqualTo("-/-");

        verifications.claim(id);
        long audited = adminJdbc.queryForObject("SELECT count(*) FROM audit_log", Long.class);
        verifications.storeProgress(id, 2, null);
        verifications.storeProgress(id, 3, 7);
        assertThat(progress(id)).isEqualTo("3/7");
        assertThat(adminJdbc.queryForObject("SELECT count(*) FROM audit_log", Long.class)).isEqualTo(audited);

        verifications.fail(id, "stopped");
        verifications.storeProgress(id, 4, null);
        assertThat(progress(id)).as("ended").isEqualTo("3/7");
    }

    private String progress(long id) {
        return jdbc.queryForObject("SELECT coalesce(progress_step::text, '-') || '/' || coalesce(progress_run::text, '-')"
                + " FROM verification_run WHERE id = ?", String.class, id);
    }

    @Test
    void jobWithoutAWorkerIsEndedAndCanBeRequestedAgain() throws Exception {
        java.time.Duration grace = java.time.Duration.ofSeconds(30);
        Ids ids = setUpProject();
        long id = requests().request(request(ids));
        verifications.claim(id);
        assertThat(verifications.failAbandoned(grace, null, "gone")).as("claimed a moment ago").isEmpty();
        adminJdbc.update("UPDATE verification_run SET requested_at = now() - interval '6 minutes',"
                + " started_at = now() - interval '5 minutes' WHERE id = ?", id);

        VerificationRepository.Lease lease = verifications.lease(id);
        assertThat(verifications.failAbandoned(grace, null, "gone")).as("a worker holds the lease").isEmpty();
        lease.close();
        assertThat(verifications.failAbandoned(grace, id, "gone")).as("the job of this process").isEmpty();

        assertThat(verifications.failAbandoned(grace, null, "gone")).singleElement().satisfies(a -> {
            assertThat(a.id()).isEqualTo(id);
            assertThat(a.projectId()).isEqualTo(ids.project());
            assertThat(a.duration()).isGreaterThanOrEqualTo(java.time.Duration.ofMinutes(5));
        });
        assertThat(verifications.find(id).orElseThrow().failureReason()).isEqualTo("gone");
        assertThat(requests().request(request(ids))).isGreaterThan(id);
    }
}
