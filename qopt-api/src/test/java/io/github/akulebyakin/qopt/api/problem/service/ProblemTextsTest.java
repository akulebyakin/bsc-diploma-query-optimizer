package io.github.akulebyakin.qopt.api.problem.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProblemTextsTest {

    @Test
    void titleNamesTheTableOfTheEvidenceOrOfTheQuery() {
        assertThat(ProblemTexts.title(ProblemType.N_PLUS_ONE, "select v.id from visits v where v.pet_id = ?", null))
                .isEqualTo("Repeated queries on visits");
        assertThat(ProblemTexts.title(ProblemType.FULL_SCAN, "select 1 from owners", "public_owners"))
                .isEqualTo("Full scan of public_owners");
        assertThat(ProblemTexts.title(ProblemType.FULL_SCAN, "SELECT * FROM app.owners o", null))
                .isEqualTo("Full scan of app.owners");
        assertThat(ProblemTexts.title(ProblemType.N_PLUS_ONE, "select 1", null)).isEqualTo("Repeated queries");
        assertThat(ProblemTexts.title(ProblemType.FULL_SCAN, null, null)).isEqualTo("Full table scan");
    }

    @Test
    void summaryUsesTheEvidence() {
        assertThat(ProblemTexts.summary(ProblemType.N_PLUS_ONE, 14, null)).isEqualTo("14 repeated queries per request");
        assertThat(ProblemTexts.summary(ProblemType.N_PLUS_ONE, null, null)).isEqualTo("Repeated queries (N+1)");
        assertThat(ProblemTexts.summary(ProblemType.FULL_SCAN, null, 100010.4)).isEqualTo("about 100,010 rows read");
        assertThat(ProblemTexts.summary(ProblemType.FULL_SCAN, null, null)).isEqualTo("Full table scan");
    }

    @Test
    void placeInCodeIsSimpleClassAndMethod() {
        assertThat(ProblemTexts.placeInCode("org.example.OwnerController", "showOwner"))
                .isEqualTo("OwnerController.showOwner()");
        assertThat(ProblemTexts.placeInCode("OwnerController", null)).isEqualTo("OwnerController");
        assertThat(ProblemTexts.placeInCode(null, "showOwner")).isNull();
    }

    @Test
    void readQueriesAreSelectOrWith() {
        assertThat(ProblemTexts.isReadQuery("  SELECT 1")).isTrue();
        assertThat(ProblemTexts.isReadQuery("(select 1) union (select 2)")).isTrue();
        assertThat(ProblemTexts.isReadQuery("with x as (select 1) select * from x")).isTrue();
        assertThat(ProblemTexts.isReadQuery("update owners set city = ?")).isFalse();
        assertThat(ProblemTexts.isReadQuery("selection")).isFalse();
        assertThat(ProblemTexts.isReadQuery(null)).isFalse();
    }

    /** Cases of the former {@code VerificationRules.changesData}, which the verification feature now reads from here. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "select o.id from owners o|true",
            "  (SELECT 1)|true",
            "WITH x AS (select 1) select * from x|true",
            "selection_of_rows()|false",
            "insert into owners values (?)|false",
            "update owners set a = ?|false",
            "with_cte|false",
            "select|true"})
    void onlySelectAndWithAreReadQueries(String sql, boolean read) {
        assertThat(ProblemTexts.isReadQuery(sql)).isEqualTo(read);
    }

    @Test
    void onlyABatchWriteIsVerifiedAlthoughItsStatementWrites() {
        String insert = "insert into visits (pet_id, visit_date) values (?, ?)";
        assertThat(ProblemTexts.changesData(RecommendationKind.BATCH_WRITE, insert)).isFalse();
        assertThat(ProblemTexts.changesData(RecommendationKind.CREATE_INDEX, insert)).isTrue();
        assertThat(ProblemTexts.changesData(RecommendationKind.CREATE_INDEX, "select 1")).isFalse();
    }
}
