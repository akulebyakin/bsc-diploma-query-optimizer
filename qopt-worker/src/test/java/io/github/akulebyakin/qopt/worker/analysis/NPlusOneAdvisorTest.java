package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

import org.junit.jupiter.api.Test;

class NPlusOneAdvisorTest {

    static NPlusOneFinding finding(String sql, String parentSql, int repeatMax) {
        return new NPlusOneFinding("GET /owners", StatementFingerprint.of(sql), sql, "p", parentSql, 31, repeatMax, 15.5, 2,
                1000, 0.5, Rows.CONTROLLER);
    }

    @Test
    void petClinicVisits() {
        NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.advise(finding(Rows.VISITS_SQL, Rows.PETS_SQL, 17), Optional.empty())
                .orElseThrow();
        assertThat(fix.childTable()).isEqualTo("visits");
        assertThat(fix.fkColumn()).isEqualTo("pet_id");
        assertThat(fix.parentTable()).isEqualTo("pets"); // from the parent statement without a catalog
        assertThat(fix.association()).isEqualTo("pets -> visits.pet_id");
        assertThat(fix.batchSize()).isEqualTo(32);
        assertThat(fix.beforeSql()).isEqualTo(Rows.VISITS_SQL);
        assertThat(fix.parentSql()).isEqualTo(Rows.PETS_SQL);
        assertThat(fix.afterSqlTemplate()).isEqualTo("select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description"
                + " from visits v1_0 where v1_0.pet_id in ({ids}) order by v1_0.visit_date");
        assertThat(NPlusOneAdvisor.expand(fix.afterSqlTemplate(), 3)).contains("where v1_0.pet_id in (?, ?, ?) order");
        assertThat(fix.ormChanges()).extracting(NPlusOneAdvisor.OrmChange::kind)
                .containsExactly("BATCH_SIZE", "DEFAULT_BATCH_FETCH_SIZE", "JOIN_FETCH");
        assertThat(fix.ormChanges().get(0).text()).contains("@BatchSize(size = 32)").contains("visits.pet_id");
        assertThat(fix.ormChanges().get(2).text()).contains("OwnerController.processFindForm():112");
    }

    @Test
    void catalogForeignKeyWinsOverTheParentStatement() {
        NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.advise(finding(Rows.VISITS_SQL, Rows.OWNERS_SQL, 10),
                Optional.of("pets")).orElseThrow();
        assertThat(fix.parentTable()).isEqualTo("pets");
        assertThat(fix.batchSize()).isEqualTo(16);
    }

    @Test
    void unqualifiedAndSchemaQualifiedStatements() {
        NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.advise(
                finding("SELECT id, total FROM shop.order_lines WHERE order_id = ?", null, 300), Optional.empty())
                .orElseThrow();
        assertThat(fix.childTable()).isEqualTo("order_lines");
        assertThat(fix.fkColumn()).isEqualTo("order_id");
        assertThat(fix.parentTable()).isNull();
        assertThat(fix.batchSize()).isEqualTo(256);
        assertThat(fix.afterSqlTemplate()).isEqualTo("SELECT id, total FROM shop.order_lines WHERE order_id in ({ids})");
    }

    @Test
    void noAfterVariantWhenTheRewriteIsNotSafe() {
        NPlusOneAdvisor.Fix limited = NPlusOneAdvisor.advise(finding("select * from visits v where v.pet_id = ?"
                + " order by v.visit_date desc limit ?", Rows.PETS_SQL, 12), Optional.empty()).orElseThrow();
        assertThat(limited.afterSqlTemplate()).isNull();
        assertThat(limited.afterSqlNote()).contains("LIMIT");
        assertThat(limited.ormChanges()).isNotEmpty();

        NPlusOneAdvisor.Fix extraPredicate = NPlusOneAdvisor.advise(finding("select * from visits v"
                + " where v.visit_date > ? and v.pet_id = ?", Rows.PETS_SQL, 12), Optional.empty()).orElseThrow();
        assertThat(extraPredicate.fkColumn()).isEqualTo("pet_id");
        assertThat(extraPredicate.afterSqlTemplate()).isNull();
        assertThat(extraPredicate.afterSqlNote()).contains("not the only predicate");

        NPlusOneAdvisor.Fix trailingAnd = NPlusOneAdvisor.advise(finding("select * from visits v"
                + " where v.pet_id = ? and v.deleted = false", Rows.PETS_SQL, 12), Optional.empty()).orElseThrow();
        assertThat(trailingAnd.afterSqlTemplate()).isNull();
    }

    @Test
    void noRecommendationWithoutAForeignKeyEquality() {
        assertThat(NPlusOneAdvisor.advise(finding("select * from visits v where v.visit_date > ?", null, 10),
                Optional.empty())).isEmpty();
        assertThat(NPlusOneAdvisor.advise(finding("select * from visits v", null, 10), Optional.empty())).isEmpty();
        // the compared column belongs to a joined table, not the first one
        assertThat(NPlusOneAdvisor.advise(finding("select * from visits v join pets p on p.id = v.pet_id"
                + " where p.owner_id = ?", null, 10), Optional.empty())).isEmpty();
    }

    @Test
    void statementWithoutFromOrWhereGivesNoFix() {
        assertThat(NPlusOneAdvisor.advise(finding("select pg_sleep(?)", null, 10), Optional.empty())).isEmpty();
        assertThat(NPlusOneAdvisor.firstTable("select 1")).isEmpty();
    }

    @Test
    void qualifierMayBeTheTableNameInAnyCase() {
        NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.advise(finding("select * from visits where VISITS.pet_id = ?",
                null, 10), Optional.empty()).orElseThrow();
        assertThat(fix.fkColumn()).isEqualTo("pet_id");
        assertThat(fix.afterSqlTemplate()).isEqualTo("select * from visits where VISITS.pet_id in ({ids})");
    }

    @Test
    void quotedIdentifiersAreUnquoted() {
        NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.advise(finding(
                "select * from \"Pet \"\"Visits\"\"\" v where v.\"Pet_Id\" = ?", null, 10), Optional.empty())
                .orElseThrow();
        assertThat(fix.childTable()).isEqualTo("Pet \"Visits\"");
        assertThat(fix.fkColumn()).isEqualTo("Pet_Id");
    }

    @Test
    void unknownParentIsNamedAsSuch() {
        NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.advise(finding("select * from visits v where v.pet_id = ?", null,
                10), Optional.empty()).orElseThrow();
        assertThat(fix.parentTable()).isNull();
        assertThat(fix.association()).isEqualTo("? -> visits.pet_id");
        assertThat(fix.ormChanges().get(0).text()).isEqualTo("Annotate the collection of visits rows mapped by"
                + " foreign key visits.pet_id on the entity of table (parent) with @BatchSize(size = 16)");
        assertThat(fix.summary()).startsWith("N+1 on ? -> visits.pet_id: up to 10 statements per request at"
                + " OwnerController.processFindForm():112;");
    }

    @Test
    void batchSizeIsTheNextPowerOfTwoBetween16And256() {
        assertThat(NPlusOneAdvisor.batchSize(1)).isEqualTo(16);
        assertThat(NPlusOneAdvisor.batchSize(16)).isEqualTo(16);
        assertThat(NPlusOneAdvisor.batchSize(17)).isEqualTo(32);
        assertThat(NPlusOneAdvisor.batchSize(128)).isEqualTo(128);
        assertThat(NPlusOneAdvisor.batchSize(129)).isEqualTo(256);
        assertThat(NPlusOneAdvisor.batchSize(10_000)).isEqualTo(256);
    }

    @Test
    void expandNeedsAtLeastOneId() {
        assertThat(NPlusOneAdvisor.expand("x in ({ids})", 1)).isEqualTo("x in (?)");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> NPlusOneAdvisor.expand("x in ({ids})", 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void firstTableAliasIsNotAKeyword() {
        assertThat(NPlusOneAdvisor.firstTable("select * from visits")).contains(
                new NPlusOneAdvisor.TableRef("visits", null));
        assertThat(NPlusOneAdvisor.firstTable("select * from visits WHERE id = ?")).contains(
                new NPlusOneAdvisor.TableRef("visits", null));
        assertThat(NPlusOneAdvisor.firstTable("select * from s.visits as v")).contains(
                new NPlusOneAdvisor.TableRef("s.visits", "v"));
    }

    @Test
    void codeLocationText() {
        String sql = "select * from visits v where v.pet_id = ?";
        java.util.function.Function<StatementRow.Location, String> joinFetch = location -> NPlusOneAdvisor.advise(
                new NPlusOneFinding("GET /", "f", sql, "p", null, 10, 10, 10, 1, 1, 1.0, location), Optional.empty())
                .orElseThrow().ormChanges().get(2).text();
        assertThat(joinFetch.apply(new StatementRow.Location("Repo", "load", 0))).contains("at Repo.load():0,");
        assertThat(joinFetch.apply(new StatementRow.Location("a.b.Repo", "load", -1))).contains("at Repo.load(),");
        assertThat(joinFetch.apply(new StatementRow.Location("a.b.Repo", "load", null))).contains("at Repo.load(),");
        assertThat(joinFetch.apply(new StatementRow.Location(null, "load", 3)))
                .contains("at an unknown code location,");
        assertThat(joinFetch.apply(null)).contains("at an unknown code location,");
    }

    @Test
    void whereWithoutFromGivesNoFix() {
        assertThat(NPlusOneAdvisor.advise(finding("select ? where 1 = ?", null, 10), Optional.empty())).isEmpty();
    }
}
