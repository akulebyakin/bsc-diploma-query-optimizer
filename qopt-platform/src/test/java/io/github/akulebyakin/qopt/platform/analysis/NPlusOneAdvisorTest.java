package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.api.Test;

class NPlusOneAdvisorTest {

    static NPlusOneFinding finding(String sql, String parentSql, int repeatMax) {
        return new NPlusOneFinding("GET /owners", Fingerprints.of(sql), sql, "p", parentSql, 31, repeatMax, 15.5, 2,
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
}
