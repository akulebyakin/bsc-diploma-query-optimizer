package io.github.akulebyakin.qopt.worker.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;

import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.NPlusOneChange;
import io.github.akulebyakin.qopt.replay.ReplayProgress;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.BatchForm;

import org.junit.jupiter.api.Test;

/** Preconditions the replay runner checks before it starts a container (no Docker needed). */
class SnapshotReplayRunnerTest {

    private final SnapshotReplayRunner runner = new SnapshotReplayRunner(TestContainers.defaults());

    static final String VISITS = "select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0"
            + " where v1_0.pet_id=? order by v1_0.visit_date";
    static final String PETS = "select p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,t1_0.id,t1_0.name"
            + " from pets p1_0 left join types t1_0 on t1_0.id=p1_0.type_id where p1_0.owner_id=? order by p1_0.name";
    static final List<ParamShape> ONE_ID =
            List.of(new ParamShape(1, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false));

    static ReplaySpec nPlusOne(ReplaySpec.NPlusOne fix) {
        return new ReplaySpec(1, "N_PLUS_ONE_FIX", null, VISITS, ONE_ID, "a.dump", 10, 3, 1L, 2L, 1, 1, 0, fix);
    }

    static ReplaySpec.NPlusOne fix(String parentSql, String template, String note) {
        return new ReplaySpec.NPlusOne(parentSql, parentSql == null ? null : ONE_ID, 4, 5, "visits", "pet_id", "pets",
                32, template, note);
    }

    @Test
    void kindsWithoutAReplayAreRefused() {
        ReplaySpec spec = new ReplaySpec(1, "QUERY_REWRITE", null, "select 1", List.of(), "a.dump", 10, 3, 1L, 2L);
        assertThatThrownBy(() -> runner.run(spec, Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("QUERY_REWRITE");
    }

    @Test
    void storedNPlusOneFixBecomesTheBatchFetchHibernateSends() {
        String template = VISITS.replace("v1_0.pet_id=?", "v1_0.pet_id in ({ids})");

        NPlusOneChange change = SnapshotReplayRunner.nPlusOneChange(nPlusOne(fix(PETS, template, null)));

        assertThat(change.parent().sql()).isEqualTo(PETS);
        assertThat(change.parent().shapes()).isEqualTo(ONE_ID);
        assertThat(change.childSql()).isEqualTo(VISITS);
        assertThat(change.batchSqlTemplate()).isEqualTo(VISITS.replace("v1_0.pet_id=?", "v1_0.pet_id = any (?)"));
        assertThat(change.batchForm()).isEqualTo(BatchForm.ANY_ARRAY);
        assertThat(change.batchSize()).isEqualTo(32);
        assertThat(change.parentKey()).isEqualTo(NPlusOneChange.ParentKey.foreignKey("visits", "pet_id", "pets"));
    }

    @Test
    void nPlusOneFixWithoutBatchSizeSendsAllIdsOfAParentExecutionInOneStatement() {
        String template = VISITS.replace("v1_0.pet_id=?", "v1_0.pet_id in ({ids})");
        ReplaySpec.NPlusOne noSize = new ReplaySpec.NPlusOne(PETS, ONE_ID, 1, 1, "visits", "pet_id", null, null,
                template, null);
        assertThat(SnapshotReplayRunner.nPlusOneChange(nPlusOne(noSize)).batchSize()).isZero();
    }

    @Test
    void nPlusOneFixTheWorkerFoundUnsafeIsRefusedWithItsNote() {
        ReplaySpec spec = nPlusOne(fix(PETS, null, "no IN after-variant: LIMIT, OFFSET or FETCH would apply to the"
                + " whole batch, not per parent"));
        assertThatThrownBy(() -> runner.run(spec, Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("LIMIT, OFFSET or FETCH");
    }

    @Test
    void nPlusOneWithoutARecordedParentStatementIsRefused() {
        String template = VISITS.replace("v1_0.pet_id=?", "v1_0.pet_id in ({ids})");
        assertThatThrownBy(() -> runner.run(nPlusOne(fix(null, template, null)), Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("parent statement");
    }

    @Test
    void nPlusOneWithoutItsFixOrItsStatementIsRefused() {
        assertThatThrownBy(() -> runner.run(nPlusOne(null), Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("no stored fix");
        ReplaySpec noStatement = new ReplaySpec(1, "N_PLUS_ONE_FIX", null, null, null, "a.dump", 10, 3, 1L, 2L, 0, 0,
                0, fix(PETS, "x in ({ids})", null));
        assertThatThrownBy(() -> runner.run(noStatement, Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("recorded");
        assertThatThrownBy(() -> runner.run(nPlusOne(fix(PETS, "select 1 from visits", null)),
                Path.of("/nowhere/a.dump"), ReplayProgress.NONE)).isInstanceOf(ReplayRefusedException.class).hasMessageContaining("in (");
    }

    @Test
    void nPlusOneWithAMissingCopyFileIsRefusedBeforeAContainerStarts() {
        String template = VISITS.replace("v1_0.pet_id=?", "v1_0.pet_id in ({ids})");
        assertThatThrownBy(() -> runner.run(nPlusOne(fix(PETS, template, null)), Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("a.dump");
    }

    @Test
    void latencyInMillisecondsBecomesNanoseconds() {
        assertThat(ReplaySpecs.nanos(new java.math.BigDecimal("0.250"))).isEqualTo(250_000L);
        assertThat(ReplaySpecs.nanos(null)).isZero();
        assertThatThrownBy(() -> new ReplaySpec(1, "CREATE_INDEX", null, null, null, "a.dump", 10, 3, 1L, 2L, 0, 0,
                -1, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void indexSuggestionWithoutItsStatementIsRefused() {
        ReplaySpec spec = new ReplaySpec(1, "CREATE_INDEX", "CREATE INDEX i ON t (c)", null, null, "a.dump", 10, 3,
                1L, 2L);
        assertThatThrownBy(() -> runner.run(spec, Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("recorded");
    }

    @Test
    void indexSuggestionWithoutDdlIsRefused() {
        ReplaySpec spec = new ReplaySpec(1, "CREATE_INDEX", null, "select c from t where c = ?", List.of(), "a.dump",
                10, 3, 1L, 2L);
        assertThatThrownBy(() -> runner.run(spec, Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("CREATE INDEX");
    }

    @Test
    void missingCopyFileIsRefusedBeforeAContainerStarts() {
        ReplaySpec spec = new ReplaySpec(1, "CREATE_INDEX", "CREATE INDEX i ON t (c)", "select c from t where c = ?",
                List.of(), "a.dump", 10, 3, 1L, 2L);
        assertThatThrownBy(() -> runner.run(spec, Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("a.dump");
    }

    static final String INDEX_DOC = """
            {"schemaVersion": 1, "snapshot": {"file": "x.dump"},
             "change": {"kind": "CREATE_INDEX", "ddl": "%s",
                        "statements": [{"sql": "select c from t where c = ?",
                                        "shapes": [{"index": 1, "jdbcType": "INTEGER", "isNull": false,
                                                    "length": "NOT_APPLICABLE", "leadingWildcard": false,
                                                    "trailingWildcard": false}]}]},
             "measurement": {"measuredRuns": 12}}""";

    static ReplaySpec indexWithScenario(String scenarioDdl) {
        return new ReplaySpec(1, "CREATE_INDEX", "CREATE INDEX i ON t (c)", "select c from t where c = ?", List.of(),
                "a.dump", 10, 3, 1L, 2L).withScenario(7, INDEX_DOC.formatted(scenarioDdl));
    }

    @Test
    void storedScenarioOfTheSuggestionIsRead() {
        assertThat(SnapshotReplayRunner.storedScenario(indexWithScenario("CREATE INDEX i ON t (c)"))
                .measurement().measuredRuns()).isEqualTo(12);
    }

    @Test
    void storedScenarioWithAnotherIndexIsRefused() {
        assertThatThrownBy(() -> SnapshotReplayRunner.storedScenario(indexWithScenario("CREATE INDEX j ON t (c)")))
                .isInstanceOf(ReplayRefusedException.class)
                .hasMessage("stored scenario version 7 describes another change than the suggestion: index DDL");
    }

    @Test
    void storedScenarioThatIsNoLongerValidIsRefused() {
        ReplaySpec spec = new ReplaySpec(1, "CREATE_INDEX", "CREATE INDEX i ON t (c)", "select c from t where c = ?",
                List.of(), "a.dump", 10, 3, 1L, 2L).withScenario(7, "{\"schemaVersion\": 2}");
        assertThatThrownBy(() -> SnapshotReplayRunner.storedScenario(spec))
                .isInstanceOf(ReplayRefusedException.class).hasMessageStartingWith("stored scenario version 7 is not valid");
    }

    @Test
    void storedScenarioOfAnotherKindIsRefused() {
        ReplaySpec spec = nPlusOne(fix(PETS, "select v from visits v where v.pet_id in ({ids})", null))
                .withScenario(7, INDEX_DOC.formatted("CREATE INDEX i ON t (c)"));
        assertThatThrownBy(() -> SnapshotReplayRunner.storedScenario(spec))
                .hasMessageContaining("kind CREATE_INDEX instead of N_PLUS_ONE_FIX");
    }

    @Test
    void scenarioVersionNeedsItsDocument() {
        assertThatThrownBy(() -> new ReplaySpec(1, "CREATE_INDEX", null, null, null, "a.dump", 10, 3, 1L, 2L, 0, 0, 0,
                null, 7L, null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aBatchWriteNeedsItsStatementAndRowCount() {
        // ADR 0066: checked before the copy is restored
        ReplaySpec noRows = new ReplaySpec(1, "BATCH_WRITE", null, "insert into visits (pet_id) values (?)",
                List.of(), "a.dump", 10, 3, 1L, 2L, 0, 0, 0, null, null, null, null);
        assertThatThrownBy(() -> runner.run(noRows, Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("row count");
        ReplaySpec missingFile = new ReplaySpec(1, "BATCH_WRITE", null, "insert into visits (pet_id) values (?)",
                List.of(), "a.dump", 10, 3, 1L, 2L, 0, 0, 0, null, null, null, 12);
        assertThatThrownBy(() -> runner.run(missingFile, Path.of("/nowhere/a.dump"), ReplayProgress.NONE))
                .isInstanceOf(ReplayRefusedException.class);
    }
}
