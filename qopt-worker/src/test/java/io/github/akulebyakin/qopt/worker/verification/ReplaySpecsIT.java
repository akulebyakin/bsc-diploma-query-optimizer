package io.github.akulebyakin.qopt.worker.verification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.worker.testsupport.TestBatches;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Defect E2E-3 of the PetClinic end-to-end test: the replayed parameter shapes are the combination most recorded
 * executions had, the newest on a tie, not the shapes of the latest execution alone. Needs Docker.
 */
class ReplaySpecsIT extends AbstractVerificationIT {

    static final ParamShape PREFIX = new ParamShape(1, "VARCHAR", false, LengthBucket.UP_TO_8, false, true);
    static final ParamShape MATCH_ALL = new ParamShape(1, "VARCHAR", false, LengthBucket.EMPTY, false, true);
    static final ParamShape CONTAINS = new ParamShape(1, "VARCHAR", false, LengthBucket.UP_TO_8, true, true);

    @Autowired
    ReplaySpecs specs;

    static StatementEvent owners(String requestId, long startedAt, ParamShape shape) {
        return new StatementEvent(requestId, "GET /owners", startedAt, 412_000L, TestBatches.OWNERS_SQL, List.of(shape),
                new CodeLocation("org.springframework.samples.petclinic.owner.OwnerController", "processFindForm", 112),
                1, true);
    }

    long verificationFor(List<StatementEvent> statements) {
        long project = fixtures.project("petclinic");
        fixtures.batch(project, TestBatches.batch(statements));
        long recommendation = fixtures.recommendation(project, TestBatches.OWNERS_SQL, "CREATE_INDEX",
                "CREATE INDEX i ON owners (last_name)");
        long snapshot = fixtures.snapshot(project, "petclinic.dump");
        return requests().request(request(new Ids(project, recommendation, snapshot)));
    }

    @Test
    void theMostFrequentShapesWinOverAnAtypicalLastExecution() {
        // three prefix searches, then one empty search (match-all) and, last, one "contains" search
        long id = verificationFor(List.of(owners("r1", 1L, PREFIX), owners("r2", 2L, PREFIX), owners("r3", 3L, PREFIX),
                owners("r4", 4L, MATCH_ALL), owners("r5", 5L, CONTAINS)));

        ReplaySpec spec = specs.load(id);

        assertThat(spec.shapes()).containsExactly(PREFIX);
        assertThat(spec.shapeExecutions()).isEqualTo(3);
        assertThat(spec.recordedExecutions()).isEqualTo(5);
    }

    @Test
    void onATieTheNewestShapesWin() {
        long id = verificationFor(List.of(owners("r1", 1L, MATCH_ALL), owners("r2", 2L, PREFIX)));

        ReplaySpec spec = specs.load(id);

        assertThat(spec.shapes()).containsExactly(PREFIX);
        assertThat(spec.shapeExecutions()).isEqualTo(1);
        assertThat(spec.recordedExecutions()).isEqualTo(2);
    }

    @Test
    void onlyTheExecutionsOfTheChosenPeriodCount() {
        long now = System.currentTimeMillis();
        long day = 86_400_000L;
        long id = verificationFor(List.of(owners("r1", now - 3 * day, MATCH_ALL), owners("r2", now - 3 * day, MATCH_ALL),
                owners("r3", now - 1000, PREFIX)));

        assertThat(specs.load(id).shapes()).containsExactly(MATCH_ALL);
        adminJdbc.update("UPDATE verification_run SET workload_period = '24h' WHERE id = ?", id);
        assertThat(specs.load(id).shapes()).containsExactly(PREFIX);
        assertThat(specs.load(id).recordedExecutions()).isEqualTo(1);
        adminJdbc.update("UPDATE verification_run SET workload_period = '7d' WHERE id = ?", id);
        assertThat(specs.load(id).recordedExecutions()).isEqualTo(3);
    }

    @Test
    void withoutARecordedExecutionThereAreNoShapes() {
        long project = fixtures.project("petclinic");
        fixtures.batch(project, TestBatches.twoStatements());
        long recommendation = fixtures.recommendation(project, TestBatches.OWNERS_SQL, "CREATE_INDEX", null);
        adminJdbc.update("UPDATE recommendation SET before_sql = 'select 1 from owners' WHERE id = ?", recommendation);
        long id = requests().request(request(new Ids(project, recommendation,
                fixtures.snapshot(project, "petclinic.dump"))));

        ReplaySpec spec = specs.load(id);

        assertThat(spec.shapes()).isNull();
        assertThat(spec.shapeExecutions()).isZero();
        assertThat(spec.recordedExecutions()).isZero();
    }
}
