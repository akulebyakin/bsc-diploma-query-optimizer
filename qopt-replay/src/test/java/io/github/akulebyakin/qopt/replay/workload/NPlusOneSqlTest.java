package io.github.akulebyakin.qopt.replay.workload;

import io.github.akulebyakin.qopt.replay.FocusedStatement;
import io.github.akulebyakin.qopt.replay.IndexChange;
import io.github.akulebyakin.qopt.replay.NPlusOneChange;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NPlusOneSqlTest {

    private static final String CHILD = "select v.id, v.pet_id from visits v where v.pet_id = ?";

    @Test
    void batchTemplateAndExpansion() {
        String template = NPlusOneWorkload.batchTemplateOf(CHILD);
        assertThat(template).isEqualTo("select v.id, v.pet_id from visits v where v.pet_id in (?)");
        assertThat(NPlusOneWorkload.expandInList(template, 3))
                .isEqualTo("select v.id, v.pet_id from visits v where v.pet_id in (?, ?, ?)");
        assertThat(NPlusOneWorkload.expandInList("select * from visits v where v.pet_id IN( ? ) order by v.id", 2))
                .isEqualTo("select * from visits v where v.pet_id in (?, ?) order by v.id");
    }

    @Test
    void malformedTemplatesAreRejected() {
        assertThatThrownBy(() -> NPlusOneWorkload.expandInList("select * from visits where pet_id = ?", 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NPlusOneWorkload.expandInList("select * from v where a in (?) and b in (?)", 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NPlusOneWorkload.expandInList("select * from v where a in (?) and b = ?", 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NPlusOneWorkload.batchTemplateOf("select * from v where a = ? and b = ?"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void changesAcceptOnlySelectsAndCreateIndex() {
        FocusedStatement parent = new FocusedStatement("select p.id from pets p where p.owner_id = ?", List.of());
        assertThat(NPlusOneChange.batchFetch(parent, "id", CHILD).batchSqlTemplate()).contains("in (?)");
        assertThatThrownBy(() -> new NPlusOneChange(parent, "id", "delete from visits where pet_id = ?", "select 1 where 1 in (?)"))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("only SELECT");
        assertThatThrownBy(() -> new NPlusOneChange(parent, "id", CHILD, CHILD))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("IN (?)");

        FocusedStatement st = new FocusedStatement("select * from owners o where o.id = ?", List.of());
        assertThat(new IndexChange("CREATE INDEX ON owners (last_name text_pattern_ops);", List.of(st)).ddl()).isNotBlank();
        assertThatThrownBy(() -> new IndexChange("drop table owners", List.of(st))).isInstanceOf(ReplayRefusedException.class);
        assertThatThrownBy(() -> new IndexChange("create index on owners(id); drop table owners", List.of(st)))
                .isInstanceOf(ReplayRefusedException.class);
        assertThatThrownBy(() -> new IndexChange("create index on owners(id)", List.of(
                new FocusedStatement("update owners set city = ?", List.of())))).isInstanceOf(ReplayRefusedException.class);
    }
}
