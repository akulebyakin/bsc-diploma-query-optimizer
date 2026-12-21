package io.github.akulebyakin.qopt.replay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.BatchForm;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Input checks of the verification requests ({@link IndexChange}, {@link NPlusOneChange}) and of {@link Verifier}. */
class ChangeValidationTest {

    private static final FocusedStatement OWNERS = new FocusedStatement("select * from owners o where o.id = ?",
            List.of());
    private static final String CHILD = "select v.id from visits v where v.pet_id = ?";

    @Test
    void indexChangeNeedsStatements() {
        assertThatThrownBy(() -> new IndexChange("create index on owners (id)", List.of()))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("no statements to replay");
    }

    @Test
    void indexChangeAcceptsUniqueIndexesAndQuotedOrQualifiedTables() {
        FocusedStatement quoted = new FocusedStatement("select * from \"Owners\" o where o.id = ?", List.of());
        assertThatCode(() -> new IndexChange("CREATE UNIQUE INDEX i ON \"Owners\" (id)", List.of(quoted)))
                .doesNotThrowAnyException();
        assertThatCode(() -> new IndexChange("create index i on public.\"Owners\" (id)", List.of(quoted)))
                .doesNotThrowAnyException();
        assertThatCode(() -> new IndexChange("create index i on public.owners (id)", List.of(OWNERS)))
                .doesNotThrowAnyException();
        // a quoted name is exact: "Owners" is not the table owners
        assertThatThrownBy(() -> new IndexChange("create index i on \"Owners\" (id)", List.of(OWNERS)))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("indexed table Owners");
    }

    @Test
    void indexChangeWithoutATableIsRefused() {
        assertThatThrownBy(() -> new IndexChange("create index i", List.of(OWNERS)))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("cannot find the indexed table");
    }

    @Test
    void aSecondStatementAfterASelectIsRefused() {
        FocusedStatement chained = new FocusedStatement(
                "select * from owners o where o.id = ?; copy owners to program 'true'", List.of());
        assertThatThrownBy(() -> new IndexChange("create index on owners (id)", List.of(chained)))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("only a single statement");
        assertThatThrownBy(() -> new NPlusOneChange(OWNERS, "id", CHILD + "; select 1",
                "select v.id from visits v where v.pet_id in (?)", BatchForm.IN_LIST))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("only a single statement");
        FocusedStatement trailing = new FocusedStatement("select * from owners o where o.id = ? ;", List.of());
        assertThatCode(() -> new IndexChange("create index on owners (id)", List.of(trailing)))
                .doesNotThrowAnyException();
    }

    @Test
    void indexChangeReplaysOnlySelects() {
        FocusedStatement update = new FocusedStatement("update owners set city = ? where id = ?", List.of());
        assertThatThrownBy(() -> new IndexChange("create index on owners (id)", List.of(OWNERS, update)))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("only SELECT statements");
    }

    @Test
    void nPlusOneChangeChecksEveryStatement() {
        FocusedStatement parent = new FocusedStatement("select p.id from pets p where p.owner_id = ?", List.of());
        FocusedStatement writeParent = new FocusedStatement("delete from pets where owner_id = ?", List.of());
        assertThatThrownBy(() -> new NPlusOneChange(writeParent, "id", CHILD,
                "select v.id from visits v where v.pet_id in (?)", BatchForm.IN_LIST))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("only SELECT");
        assertThatThrownBy(() -> new NPlusOneChange(parent, "id", CHILD,
                "delete from visits where pet_id in (?)", BatchForm.IN_LIST))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("only SELECT");
        assertThatThrownBy(() -> new NPlusOneChange(parent, "id", "select v.id from visits v",
                "select v.id from visits v where v.pet_id in (?)", BatchForm.IN_LIST))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("exactly one placeholder");
        assertThatThrownBy(() -> new NPlusOneChange(parent, "id", "select v.id from visits v where v.a = ? and v.b = ?",
                "select v.id from visits v where v.pet_id in (?)", BatchForm.IN_LIST))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("exactly one placeholder");
        assertThatThrownBy(() -> new NPlusOneChange(parent, (String) null, CHILD, CHILD, BatchForm.IN_LIST))
                .isInstanceOf(NullPointerException.class).hasMessageContaining("label");
        assertThatThrownBy(() -> NPlusOneChange.batchFetch(parent, NPlusOneChange.ParentKey.label("id"), CHILD,
                BatchForm.ANY_ARRAY, -1))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("batch size");
    }

    @Test
    void parentKeyIsALabelOrAForeignKey() {
        assertThat(NPlusOneChange.ParentKey.label("id")).hasToString("id");
        assertThat(NPlusOneChange.ParentKey.foreignKey("visits", "pet_id", null))
                .hasToString("column referenced by visits.pet_id");
        assertThatThrownBy(() -> new NPlusOneChange.ParentKey(null, "visits", null, "pets"))
                .isInstanceOf(IllegalArgumentException.class);
        FocusedStatement parent = new FocusedStatement("select p.id from pets p where p.owner_id = ?", List.of());
        NPlusOneChange change = NPlusOneChange.batchFetch(parent,
                NPlusOneChange.ParentKey.foreignKey("visits", "pet_id", "pets"), CHILD, BatchForm.ANY_ARRAY, 32);
        assertThat(change.batchSize()).isEqualTo(32);
        assertThat(change.batchSqlTemplate()).contains("= any (?)");
    }

    @Test
    void verifierNeedsAtLeastTheVerdictsMinimumOfMeasuredRuns() {
        MeasurementConfig tenRuns = MeasurementConfig.defaults();
        assertThatCode(() -> new Verifier(null, tenRuns, SynthesisConfig.defaults(),
                VerdictConfig.defaults().withMinRuns(10))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new Verifier(null, tenRuns, SynthesisConfig.defaults(),
                VerdictConfig.defaults().withMinRuns(11)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("minRuns");
    }

    @Test
    void synthesisConfigLimitsAndWithers() {
        assertThat(new SynthesisConfig(1, 0, 0).parameterSets()).isEqualTo(1);
        assertThatThrownBy(() -> new SynthesisConfig(0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SynthesisConfig(1, 0, -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SynthesisConfig(1, 0, 0, 0, 0, 1)).hasMessage("rowLimit must be at least 1");
        assertThatThrownBy(() -> new SynthesisConfig(1, 0, 0, 1, -1, 1)).hasMessage("rowOffset must not be negative");
        assertThatThrownBy(() -> new SynthesisConfig(1, 0, 0, 1, 0, 0)).hasMessage("arrayElements must be at least 1");
        SynthesisConfig d = SynthesisConfig.defaults();
        assertThat(List.of(d.rowLimit(), d.rowOffset(), d.arrayElements())).containsExactly(20, 0, 16);
        SynthesisConfig custom = new SynthesisConfig(2, 3, 4, 5, 6, 7);
        assertThat(custom.withSeed(8).withParameterSets(9)).isEqualTo(new SynthesisConfig(9, 8, 4, 5, 6, 7));
        assertThat(d.withParameterSets(4).parameterSets()).isEqualTo(4);
        assertThat(d.withSeed(9).seed()).isEqualTo(9);
        assertThat(d.withParameterSets(4).withSeed(9).withParameterSets(10).withSeed(SynthesisConfig.DEFAULT_SEED))
                .isEqualTo(d);
    }

    @Test
    void quotedTableNameMayContainADot() {
        FocusedStatement dotted = new FocusedStatement("select * from \"my.table\" t where t.id = ?", List.of());
        assertThatCode(() -> new IndexChange("create index i on \"my.table\" (id)", List.of(dotted)))
                .doesNotThrowAnyException();
        assertThatCode(() -> new IndexChange("create index i on s.\"my.table\" (id)", List.of(dotted)))
                .doesNotThrowAnyException();
    }
}
