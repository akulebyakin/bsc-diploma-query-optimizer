package io.github.akulebyakin.qopt.worker.analysis;

import io.github.akulebyakin.qopt.protocol.MappingReport.Fetch;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationKind;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;
import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

import org.junit.jupiter.api.Test;

class NPlusOneAdvisorTest {

    static NPlusOneFinding finding(String sql, String parentSql, int repeatMax) {
        return new NPlusOneFinding("GET /owners", StatementFingerprint.of(sql), sql, "p", parentSql, 31, repeatMax, 15.5, 2,
                1000, 0.5, Rows.CONTROLLER, java.util.Map.of());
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
        assertThat(fix.ormChanges()).containsExactly(
                new OrmChange("BATCH_SIZE", "pets -> visits.pet_id", "@BatchSize(size = 32)"),
                new OrmChange("DEFAULT_BATCH_FETCH_SIZE", "pets -> visits.pet_id",
                        "spring.jpa.properties.hibernate.default_batch_fetch_size=32"),
                new OrmChange("JOIN_FETCH", "pets -> visits.pet_id", "left join fetch pets.visits"));
        // the explanation of where each snippet goes is in the summary, not in the snippets
        assertThat(fix.summary()).isEqualTo("N+1 on pets -> visits.pet_id: up to 17 statements per request at"
                + " OwnerController.processFindForm():112; batch the loads with @BatchSize(size = 32) on the visits"
                + " collection of the pets entity, or with hibernate.default_batch_fetch_size, or read them by JOIN"
                + " FETCH in that query (entity association not inferred from SQL; named by table and foreign key)");
    }

    /**
     * Defect E2E-1: qopt-api shows the first snippet as the change and every snippet as an added line of the diff, so a
     * snippet is code that can be pasted, never prose, and every change names its target.
     */
    @Test
    void snippetsAreCodeAndEveryChangeHasATarget() {
        for (Optional<String> referenced : java.util.List.of(Optional.<String>empty(), Optional.of("pets"))) {
            for (String parentSql : java.util.Arrays.asList(Rows.PETS_SQL, null)) {
                NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.advise(finding(Rows.VISITS_SQL, parentSql, 40), referenced)
                        .orElseThrow();
                assertThat(fix.ormChanges()).extracting(OrmChange::type).containsExactly(OrmChange.BATCH_SIZE,
                        OrmChange.DEFAULT_BATCH_FETCH_SIZE, OrmChange.JOIN_FETCH);
                assertThat(fix.ormChanges()).allSatisfy(change -> {
                    assertThat(change.target()).isEqualTo(fix.association());
                    assertThat(change.snippet()).isNotBlank().doesNotContain("\n")
                            .doesNotStartWith("Or ").doesNotStartWith("Annotate").doesNotContain(" rows ");
                });
                assertThat(fix.ormChanges().get(0).snippet()).matches("@BatchSize\\(size = \\d+\\)");
                assertThat(fix.ormChanges().get(1).snippet())
                        .matches("spring\\.jpa\\.properties\\.hibernate\\.default_batch_fetch_size=\\d+");
                assertThat(fix.ormChanges().get(2).snippet()).matches("left join fetch \\w+\\.\\w+");
            }
        }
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
    void repeatedAggregateIsReplacedByOneGroupedQuery() {
        NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.advise(finding("select count(*) from article_favorites f"
                + " where f.article_id = ?", "select a.id from articles a order by a.id desc limit 20", 20),
                Optional.empty()).orElseThrow();
        assertThat(fix.afterSqlTemplate()).isEqualTo("select f.article_id, count(*) from article_favorites f"
                + " where f.article_id in ({ids}) group by f.article_id");
        // @BatchSize and JOIN FETCH load entities; they do nothing for an aggregate query
        assertThat(fix.ormChanges()).containsExactly(new OrmChange(OrmChange.GROUP_BY_QUERY,
                "articles -> article_favorites.article_id", "select f.article_id, count(*) from article_favorites f"
                + " where f.article_id in (:ids) group by f.article_id"));
        assertThat(fix.summary()).contains("GROUP BY").doesNotContain("@BatchSize").doesNotContain("JOIN FETCH");
    }

    @Test
    void repeatedAggregateWithAnotherPredicateHasNoAfterVariant() {
        NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.advise(finding("select max(v.visit_date), count(v.id) from visits v"
                + " where v.pet_id = ? and v.deleted = ?", Rows.PETS_SQL, 12), Optional.empty()).orElseThrow();
        assertThat(fix.afterSqlTemplate()).isNull();
        assertThat(fix.ormChanges()).containsExactly(new OrmChange(OrmChange.GROUP_BY_QUERY, fix.association(),
                "group by v.pet_id"));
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
        assertThat(fix.ormChanges()).extracting(OrmChange::target).containsOnly("? -> visits.pet_id");
        assertThat(fix.ormChanges().get(2).snippet()).isEqualTo("left join fetch parent.visits");
        assertThat(fix.summary()).contains("on the visits collection of the (parent) entity,");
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
        java.util.function.Function<StatementRow.Location, String> summary = location -> NPlusOneAdvisor.advise(
                new NPlusOneFinding("GET /", "f", sql, "p", null, 10, 10, 10, 1, 1, 1.0, location, java.util.Map.of()), Optional.empty())
                .orElseThrow().summary();
        assertThat(summary.apply(new StatementRow.Location("Repo", "load", 0))).contains("at Repo.load():0;");
        assertThat(summary.apply(new StatementRow.Location("a.b.Repo", "load", -1))).contains("at Repo.load();");
        assertThat(summary.apply(new StatementRow.Location("a.b.Repo", "load", null)))
                .contains("at Repo.load();");
        assertThat(summary.apply(new StatementRow.Location(null, "load", 3)))
                .contains("at an unknown code location;");
        assertThat(summary.apply(null)).contains("at an unknown code location;");
    }

    @Test
    void whereWithoutFromGivesNoFix() {
        assertThat(NPlusOneAdvisor.advise(finding("select ? where 1 = ?", null, 10), Optional.empty())).isEmpty();
    }

    private static final String PASSPORT_SQL = "select p1_0.id,p1_0.number from passports p1_0 where p1_0.owner_id=?";

    /** Hibernate cannot batch the side of a one-to-one without the foreign key (ADR 0105). */
    @Test
    void aOneToOneWithoutTheForeignKeyIsLoadedByTheQueryOfItsOwner() {
        AssociationMapping passport = new AssociationMapping("com.example.Owner", "passport",
                AssociationKind.ONE_TO_ONE, Fetch.EAGER, "passports", null, 0, "owner", Fetch.LAZY, "owner_id");
        NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.adviseOneToOne(finding(PASSPORT_SQL, Rows.OWNERS_SQL, 17),
                Optional.of("owners"), passport).orElseThrow();
        assertThat(fix.ormChanges()).containsExactly(
                new OrmChange("JOIN_FETCH", "owners -> passports.owner_id", "left join fetch owner.passport"),
                new OrmChange("ENTITY_GRAPH", "owners -> passports.owner_id",
                        "@EntityGraph(attributePaths = \"passport\")"));
        assertThat(fix.batchSize()).isNull();
        assertThat(fix.summary()).contains("load Owner.passport in the query that reads Owner")
                .contains("have no effect");
        assertThat(fix.afterSqlTemplate()).contains("owner_id in ({ids})");
    }

    @Test
    void repeatsInTransactionsOfTheirOwnGetNoBatchSize() {
        NPlusOneFinding found = new NPlusOneFinding("JOB Mailer.send", "f", Rows.VISITS_SQL, null, null, 34, 17, 17, 2,
                1000, 0.5, Rows.CONTROLLER, java.util.Map.of(), true);
        NPlusOneAdvisor.Fix fix = NPlusOneAdvisor.advise(found, Optional.of("pets")).orElseThrow();
        assertThat(fix.ormChanges()).containsExactly(
                new OrmChange("FIND_ALL_BY_ID", "visits.pet_id", "where pet_id in (:ids)"));
        assertThat(fix.batchSize()).isNull();
        assertThat(fix.summary()).contains("each time in its own transaction").contains("change nothing")
                .contains("before the loop");
        assertThat(NPlusOneAdvisor.adviseById(found).orElseThrow().ormChanges().getFirst().snippet())
                .isEqualTo("findAllById(ids)");
    }
}
