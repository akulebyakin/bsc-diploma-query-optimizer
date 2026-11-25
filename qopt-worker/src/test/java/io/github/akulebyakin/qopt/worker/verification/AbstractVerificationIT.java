package io.github.akulebyakin.qopt.worker.verification;

import java.util.Arrays;

import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;
import io.github.akulebyakin.qopt.worker.testsupport.TestBatches;

import org.springframework.beans.factory.annotation.Autowired;

/** Fixtures of the verification tests: a project with a recommendation and a snapshot, a replay-shaped result. */
abstract class AbstractVerificationIT extends AbstractWorkerIT {

    static final String DIGEST = VerificationResults.DIGEST;

    @Autowired
    VerificationRepository verifications;

    /**
     * Queues verifications as the API does. The worker's role {@code qopt_worker} may not insert into
     * {@code verification_run} (V14: requests are written by {@code svc_api}), so the request side of the repository
     * runs on the owner's connection; claims and results run on the worker's own connection ({@link #verifications}).
     */
    VerificationRepository requests() {
        return new VerificationRepository(adminJdbc, json);
    }

    record Ids(long project, long recommendation, long snapshot) {
    }

    /** A project with one CREATE_INDEX recommendation and one registered snapshot (SQL fixtures). */
    Ids setUpProject() {
        long project = fixtures.project("petclinic");
        fixtures.batch(project, TestBatches.twoStatements());
        long recommendation = fixtures.recommendation(project, TestBatches.OWNERS_SQL, "CREATE_INDEX", null);
        long snapshot = fixtures.snapshot(project, "petclinic.dump");
        return new Ids(project, recommendation, snapshot);
    }

    static VerificationRepository.Request request(Ids ids) {
        return new VerificationRepository.Request(ids.project(), ids.recommendation(), ids.snapshot(), null, 10, 3,
                MeasurementConfig.DEFAULT_ORDER_SEED, SynthesisConfig.DEFAULT_SEED);
    }

    static double median(long[] values) {
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        int n = sorted.length;
        return n % 2 == 1 ? sorted[n / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0;
    }
}
