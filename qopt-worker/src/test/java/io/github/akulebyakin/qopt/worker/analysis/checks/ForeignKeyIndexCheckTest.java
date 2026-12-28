package io.github.akulebyakin.qopt.worker.analysis.checks;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.ForeignKey;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** C21: a foreign key without index is a finding only if the application needs the index (ADR 0098). */
class ForeignKeyIndexCheckTest {

    private static final String PETS = "select p1_0.id,p1_0.name from pets p1_0 where p1_0.owner_id=?";
    private static final String DELETE_OWNER = "delete from owners where id=?";

    private static FingerprintGroup group(String sql, long nanos) {
        return new FingerprintGroup(StatementFingerprint.of(sql), "GET /owners", sql, 5, nanos, Trace.LOCATION);
    }

    private static List<CheckFinding> check(FingerprintGroup... groups) {
        StubSession session = new StubSession().table("pets", 0);
        session.foreignKeysWithoutIndex.add(new ForeignKey("pets_owner_id_fkey", session.tables.get(0),
                List.of("owner_id"), "owners"));
        return new ForeignKeyIndexCheck().check(session, List.of(groups));
    }

    @Test
    void theMostExpensiveStatementThatNeedsTheIndexCarriesTheFinding() {
        assertThat(check(group(PETS, 10), group(DELETE_OWNER, 20), group("select * from pets", 99)))
                .singleElement().satisfies(f -> {
                    assertThat(f.type()).isEqualTo("FK_WITHOUT_INDEX");
                    assertThat(f.sql()).isEqualTo(DELETE_OWNER);
                    assertThat(f.endpoint()).isNull();
                    assertThat(f.subject()).isEqualTo("public.pets(owner_id)");
                    assertThat(Trace.fact(f, "foreign_key")).isEqualTo("pets.owner_id");
                    assertThat(Trace.fact(f, "filters")).isEqualTo("5");
                    assertThat(Trace.fact(f, "parent_deletes")).isEqualTo("5");
                    assertThat(Trace.fact(f, "table_rows")).isEqualTo("0");
                    assertThat(Trace.fact(f, "missing_index"))
                            .isEqualTo("CREATE INDEX \"qopt_pets_owner_id_idx\" ON \"public\".\"pets\" (\"owner_id\")");
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "select p.owner_id,p.name from pets p where p.id=?",
        "insert into pets (owner_id,name) values (?,?)",
        "update pets set owner_id=? where id=?",
        "delete from pets where id=?",
        "update owners set city=? where id=?",
        "select v.id from visits v where v.owner_id=?",
        "select o.id from owners o left join pets p on p.id=o.owner_id",
        "select id from visits where id in (select pet_id from visits, pets where owner_id=?)"})
    void aKeyThatNothingLooksUpIsNoFinding(String sql) {
        assertThat(check(group(sql, 1))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "select o.id from owners o left join pets p on o.id=p.owner_id where o.id=? | true",
        "select o.id from owners o join public.pets as p on p.owner_id = o.id | true",
        "select * from pets where owner_id in (?,?) | true",
        "select * from \"pets\" where \"pets\".\"owner_id\" = any(?) | true",
        "update pets set name=? where owner_id=? | true",
        "delete from pets where owner_id=? | true",
        "select * from owners o, pets p where o.id=p.owner_id | true",
        "select p.id from pets p join owners o on o.id=p.owner_id where o.last_name like ? | true",
        "select p.id from pets p left join owners o on o.id=p.owner_id where p.id=? | false",
        "select p.id from pets p join owners o on o.id=p.owner_id where p.name=? and o.city=? | false",
        "select p.id from pets p left join owners o on o.id=p.owner_id order by p.name | false",
        "select o.id from owners o join pets p on o.id=p.owner_id where p.id in (?,?) | false",
        "select v.id from visits v left join pets p on p.id=v.pet_id left join owners o on o.id=p.owner_id | false",
        "select * from pets where owner_id_old=? | false",
        "select * from pets_archive p where p.owner_id=? | false",
        "select * from pets p order by p.owner_id | false"})
    void anIndexHelpsOnlyWhereTheTableIsLookedUp(String sql, boolean expected) {
        assertThat(SqlShapes.looksUpBy(sql, "pets", "owner_id")).isEqualTo(expected);
    }
}
