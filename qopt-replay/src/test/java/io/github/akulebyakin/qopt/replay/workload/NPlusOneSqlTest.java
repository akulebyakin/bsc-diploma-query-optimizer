package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.FocusedStatement;
import io.github.akulebyakin.qopt.replay.IndexChange;
import io.github.akulebyakin.qopt.replay.NPlusOneChange;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.BatchForm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NPlusOneSqlTest {

    // PetClinic child statement as Hibernate 6.6 emits it without the fix (bench/petclinic/README.md)
    private static final String CHILD = "select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 "
            + "where v1_0.pet_id=? order by v1_0.visit_date";

    @Test
    void anyArrayTemplateMatchesTheCapturedHibernateForm() {
        // captured with @BatchSize(size = 20) on the pinned PetClinic, bench/petclinic/results/batchsize-*.txt
        assertThat(NPlusOneWorkload.batchTemplateOf(CHILD, BatchForm.ANY_ARRAY)).isEqualTo(
                "select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 "
                        + "where v1_0.pet_id = any (?) order by v1_0.visit_date");
    }

    @Test
    void inListTemplateAndExpansion() {
        String template = NPlusOneWorkload.batchTemplateOf("select v.id from visits v where v.pet_id = ?", BatchForm.IN_LIST);
        assertThat(template).isEqualTo("select v.id from visits v where v.pet_id in (?)");
        assertThat(NPlusOneWorkload.expandInList(template, 3)).isEqualTo("select v.id from visits v where v.pet_id in (?, ?, ?)");
        assertThat(NPlusOneWorkload.expandInList("select * from visits v where v.pet_id IN( ? ) order by v.id", 2))
                .isEqualTo("select * from visits v where v.pet_id in (?, ?) order by v.id");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "select * from visits v where v.pet_id >= ?",
            "select * from visits v where v.pet_id<=?",
            "select * from visits v where v.pet_id != ?",
            "select * from visits v where v.pet_id = ? and v.id = ?",
            "select * from visits v where v.pet_id in (?)",
    })
    void batchTemplateNeedsExactlyOneEquality(String child) {
        assertThatThrownBy(() -> NPlusOneWorkload.batchTemplateOf(child, BatchForm.ANY_ARRAY))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void malformedTemplatesAreRejected() {
        assertThatThrownBy(() -> NPlusOneWorkload.expandInList("select * from visits where pet_id = ?", 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NPlusOneWorkload.expandInList("select * from v where a in (?) and b in (?)", 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NPlusOneWorkload.validateTemplate("select * from v where a in (?) and b = ?", BatchForm.IN_LIST))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NPlusOneWorkload.validateTemplate("select * from v where a in (?)", BatchForm.ANY_ARRAY))
                .isInstanceOf(IllegalArgumentException.class);
        NPlusOneWorkload.validateTemplate("select * from v where a = ANY( ? )", BatchForm.ANY_ARRAY);
    }

    @Test
    void nPlusOneChangeDefaultsToTheArrayForm() {
        FocusedStatement parent = new FocusedStatement("select p.id from pets p where p.owner_id = ?", List.of());
        NPlusOneChange change = NPlusOneChange.batchFetch(parent, "id", CHILD);
        assertThat(change.batchForm()).isEqualTo(BatchForm.ANY_ARRAY);
        assertThat(change.batchSqlTemplate()).contains("= any (?)");
        assertThat(NPlusOneChange.batchFetch(parent, "id", CHILD, BatchForm.IN_LIST).batchSqlTemplate()).contains("in (?)");
        assertThatThrownBy(() -> new NPlusOneChange(parent, "id", "delete from visits where pet_id = ?",
                "select 1 where 1 in (?)", BatchForm.IN_LIST))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("only SELECT");
        assertThatThrownBy(() -> new NPlusOneChange(parent, "id", CHILD, CHILD, BatchForm.ANY_ARRAY))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("any (?)");
        assertThatThrownBy(() -> NPlusOneChange.batchFetch(parent, "id", "select * from visits v where v.pet_id >= ?"))
                .isInstanceOf(ReplayRefusedException.class);
    }

    @Test
    void indexChangeAcceptsOneCreateIndexOnATableTheStatementsRead() {
        FocusedStatement st = new FocusedStatement("select * from owners o where o.id = ?", List.of());
        assertThat(new IndexChange("CREATE INDEX ON owners (last_name text_pattern_ops);", List.of(st)).ddl()).isNotBlank();
        assertThat(new IndexChange("create index idx_on_x on only public.Owners (id)", List.of(st)).ddl()).isNotBlank();
        assertThatThrownBy(() -> new IndexChange("create index on pets (name)", List.of(st)))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("indexed table pets");
        assertThatThrownBy(() -> new IndexChange("drop table owners", List.of(st))).isInstanceOf(ReplayRefusedException.class);
        assertThatThrownBy(() -> new IndexChange("create index on owners(id); drop table owners", List.of(st)))
                .isInstanceOf(ReplayRefusedException.class);
        assertThatThrownBy(() -> new IndexChange("create index on owners(id)", List.of(
                new FocusedStatement("update owners set city = ?", List.of())))).isInstanceOf(ReplayRefusedException.class);
    }

    @Test
    void expansionSizeOneIsTheSmallest() {
        assertThat(NPlusOneWorkload.expandInList("select v.id from visits v where v.pet_id in (?)", 1))
                .isEqualTo("select v.id from visits v where v.pet_id in (?)");
        assertThatThrownBy(() -> NPlusOneWorkload.expandInList("select v.id from visits v where v.pet_id in (?)", 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("size must be positive");
    }

    @Test
    void templateMessagesNameTheFormAndAnyPlaceholderOutsideItCounts() {
        assertThatThrownBy(() -> NPlusOneWorkload.validateTemplate("select 1", BatchForm.ANY_ARRAY))
                .hasMessage("after-variant SQL must contain '= any (?)': select 1");
        assertThatThrownBy(() -> NPlusOneWorkload.validateTemplate("select * from v where a = any (?) or b = any (?)",
                BatchForm.ANY_ARRAY)).hasMessage("after-variant SQL must contain exactly one '= any (?)'");
        // a placeholder at the very start of the remaining text is still another placeholder
        assertThatThrownBy(() -> NPlusOneWorkload.validateTemplate("?select * from v where a in (?)", BatchForm.IN_LIST))
                .hasMessage("after-variant SQL must have no placeholder besides 'IN (?)'");
    }

    @Test
    void batchTemplateNamesTheComparisonItRefusesAndAcceptsAnEqualityAtTheStart() {
        assertThatThrownBy(() -> NPlusOneWorkload.batchTemplateOf("select * from v where a>=?", BatchForm.IN_LIST))
                .hasMessage("child SQL must compare the id with '=', not '>='");
        assertThatThrownBy(() -> NPlusOneWorkload.batchTemplateOf("select * from v where a != ?", BatchForm.IN_LIST))
                .hasMessage("child SQL must compare the id with '=', not '!='");
        assertThatThrownBy(() -> NPlusOneWorkload.batchTemplateOf("select * from v where a <> ?", BatchForm.IN_LIST))
                .hasMessage("child SQL must contain exactly one '= ?' and no other placeholder");
        assertThatThrownBy(() -> NPlusOneWorkload.batchTemplateOf("select * from v where a = ? or ? is null",
                BatchForm.IN_LIST)).isInstanceOf(IllegalArgumentException.class);
        // "= ?" at the very start has no character before it to inspect
        assertThat(NPlusOneWorkload.batchTemplateOf("= ?", BatchForm.ANY_ARRAY)).isEqualTo(" = any (?)");
    }
}
