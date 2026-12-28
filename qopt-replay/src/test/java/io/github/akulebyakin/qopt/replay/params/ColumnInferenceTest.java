package io.github.akulebyakin.qopt.replay.params;

import io.github.akulebyakin.qopt.replay.params.ParameterBinding.Column;
import io.github.akulebyakin.qopt.replay.params.ParameterBinding.Operator;
import io.github.akulebyakin.qopt.replay.params.ParameterBinding.Pagination;
import io.github.akulebyakin.qopt.replay.params.ParameterBinding.Unresolved;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ColumnInferenceTest {

    @Test
    void petClinicOwnerSearchWithMaskedEscapeAndPaging() {
        // statement as Hibernate 6 emits it for OwnerRepository.findByLastNameStartingWith, after collector masking
        String sql = "select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone "
                + "from owners o1_0 where o1_0.last_name like ? escape ? offset ? rows fetch first ? rows only";
        InferredStatement s = ColumnInference.infer(sql);

        assertThat(s.executableSql()).contains("like ? escape '\\' offset ? rows fetch first ? rows only");
        assertThat(s.notes()).singleElement().asString().contains("ESCAPE");
        assertThat(s.bindings()).containsExactly(
                new Column(1, new ColumnRef(null, "owners", "last_name"), Operator.LIKE, 0),
                new Pagination(2, "OFFSET"),
                new Pagination(3, "FETCH FIRST"));
    }

    @Test
    void petClinicVisitsChildStatement() {
        InferredStatement s = ColumnInference.infer(
                "select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 where v1_0.pet_id=?");
        assertThat(s.bindings()).containsExactly(new Column(1, new ColumnRef(null, "visits", "pet_id"), Operator.EQUALS, 0));
        assertThat(s.notes()).isEmpty();
    }

    /** A replay reads in a read-only transaction, which refuses a row lock (ADR 0098). */
    @ParameterizedTest
    @ValueSource(strings = {"for update", "FOR NO KEY UPDATE", "for share", "for key share nowait",
        "for update of o, p skip locked", "for update of public.o nowait"})
    void rowLockIsLeftOut(String lock) {
        String sql = "select o.id from owners o where o.city = ? limit ?";
        InferredStatement s = ColumnInference.infer(sql + " " + lock);

        assertThat(s.executableSql()).isEqualTo(sql);
        assertThat(s.bindings()).isEqualTo(ColumnInference.infer(sql).bindings());
        assertThat(s.notes()).singleElement().asString().contains("row lock left out");
        assertThat(ColumnInference.locksRows(sql + " " + lock)).isTrue();
    }

    @Test
    void forThatIsNoLockStays() {
        String sql = "select substring(o.city from 1 for 2) from owners o where o.id = ?";
        assertThat(ColumnInference.infer(sql).executableSql()).isEqualTo(sql);
        assertThat(ColumnInference.locksRows(sql)).isFalse();
    }

    /** Defect E2E-2: Hibernate's batch form on PostgreSQL, one array parameter compared with {@code = any}. */
    @Test
    void petClinicVisitsBatchStatementWithAnyArray() {
        InferredStatement s = ColumnInference.infer("select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description"
                + " from visits v1_0 where v1_0.pet_id = any (?) order by v1_0.visit_date");
        assertThat(s.bindings()).containsExactly(new Column(1, new ColumnRef(null, "visits", "pet_id"), Operator.ANY, 0));
        assertThat(ColumnInference.infer("select * from owners o where o.id=any(?) and o.city = ? limit ?").bindings())
                .containsExactly(new Column(1, new ColumnRef(null, "owners", "id"), Operator.ANY, 0),
                        new Column(2, new ColumnRef(null, "owners", "city"), Operator.EQUALS, 0),
                        new Pagination(3, "LIMIT"));
    }

    @Test
    void joinAliasesBetweenAndInList() {
        InferredStatement s = ColumnInference.infer("select p.id from pets p join owners as o on o.id = p.owner_id "
                + "where o.last_name = ? and p.birth_date between ? and ? and p.type_id in (?, ?, ?)");
        ColumnRef pets = new ColumnRef(null, "pets", "type_id");
        assertThat(s.bindings()).containsExactly(
                new Column(1, new ColumnRef(null, "owners", "last_name"), Operator.EQUALS, 0),
                new Column(2, new ColumnRef(null, "pets", "birth_date"), Operator.BETWEEN, 0),
                new Column(3, new ColumnRef(null, "pets", "birth_date"), Operator.BETWEEN, 1),
                new Column(4, pets, Operator.IN, 0),
                new Column(5, pets, Operator.IN, 1),
                new Column(6, pets, Operator.IN, 2));
    }

    @Test
    void comparisonsReversedNotAndSchemaQualified() {
        InferredStatement s = ColumnInference.infer("select * from public.visits v, pets p where v.id < ? and p.id >= ? "
                + "and v.description <> ? and ? = p.owner_id and v.description not like ? and p.id not in (?) "
                + "and v.visit_date not between ? and ?");
        assertThat(s.bindings()).extracting(b -> ((Column) b).operator()).containsExactly(
                Operator.COMPARISON, Operator.COMPARISON, Operator.COMPARISON, Operator.EQUALS, Operator.LIKE,
                Operator.IN, Operator.BETWEEN, Operator.BETWEEN);
        assertThat(((Column) s.bindings().get(0)).column()).isEqualTo(new ColumnRef("public", "visits", "id"));
        assertThat(((Column) s.bindings().get(3)).column()).isEqualTo(new ColumnRef(null, "pets", "owner_id"));
    }

    @Test
    void unqualifiedColumnWithOneTableAndQuotedNamesAndLimit() {
        assertThat(ColumnInference.infer("SELECT * FROM owners WHERE last_name ILIKE ? LIMIT ?").bindings())
                .containsExactly(new Column(1, new ColumnRef(null, "owners", "last_name"), Operator.LIKE, 0),
                        new Pagination(2, "LIMIT"));
        assertThat(ColumnInference.infer("select * from \"Owners\" o where o.\"LastName\" = ?").bindings())
                .containsExactly(new Column(1, new ColumnRef(null, "Owners", "LastName"), Operator.EQUALS, 0));
        assertThat(ColumnInference.infer("select * from Owners O where O.Last_Name = ?").bindings())
                .containsExactly(new Column(1, new ColumnRef(null, "owners", "last_name"), Operator.EQUALS, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "select * from owners o where lower(o.last_name) = ?",
            "select * from owners o where o.id::text = ?",
            "select * from owners o where o.id + 1 = ?",
            "select * from owners o where 1 + o.id = ?",
            "select * from owners o join pets p on p.owner_id = o.id where id = ?",
            "select * from owners o where x.id = ?",
            "select * from owners x where x.id = ? union select * from pets x where x.id = ?",
            "select ?",
            "select * from owners o where o.id = coalesce(?, 1)",
            "select * from owners o where o.id in (?, 1)",
            "select * from (select * from owners) d where d.id = ?",
            "select * from owners o where o.id <> any(?)",
            "select * from owners o where any(?) = o.id",
            "select * from owners o where o.id = any(array[?, 2])",
            "select * from owners o where o.last_name like '%' || ?",
            "select * from owners o where o.last_name like ? || '%'",
            "select * from owners o where o.id = ? + 1",
            "select * from owners o where o.id = ?::int",
    })
    void refusesWhatItCannotRelateToAColumn(String sql) {
        List<ParameterBinding> bindings = ColumnInference.infer(sql).bindings();
        assertThat(bindings).isNotEmpty().allSatisfy(b -> assertThat(b).isInstanceOf(Unresolved.class));
        assertThat(((Unresolved) bindings.get(0)).reason()).contains("near '");
    }

    @Test
    void tablesOfAStatement() {
        assertThat(ColumnInference.tables("select * from public.owners o join pets p on p.owner_id = o.id join \"Visits\" v on v.pet_id = p.id"))
                .containsExactlyInAnyOrder("owners", "pets", "Visits");
    }

    @Test
    void placeholdersInsideCommentsAndStringsAreNotParameters() {
        InferredStatement s = ColumnInference.infer("select '?' from owners o /* ? */ where o.id = ? -- ?\n");
        assertThat(s.bindings()).hasSize(1);
    }
}
