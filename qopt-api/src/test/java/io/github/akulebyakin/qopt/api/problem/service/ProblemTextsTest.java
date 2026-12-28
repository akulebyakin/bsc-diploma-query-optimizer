package io.github.akulebyakin.qopt.api.problem.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProblemTextsTest {

    private static String title(ProblemType type, String sql, String table, String filter, String subject) {
        return ProblemTexts.title(type, sql, new ProblemTexts.Evidence(table, filter, subject, null));
    }

    @Test
    void titleNamesTheTableOfTheEvidenceOrOfTheQuery() {
        assertThat(title(ProblemType.N_PLUS_ONE, "select v.id from visits v where v.pet_id = ?", null, null, null))
                .isEqualTo("Same query repeated: visits");
        assertThat(title(ProblemType.FULL_SCAN, "select 1 from owners", "public_owners", null, null))
                .isEqualTo("Search without an index: public_owners");
        assertThat(title(ProblemType.FULL_SCAN, "SELECT * FROM app.owners o", null, null, null))
                .isEqualTo("Search without an index: app.owners");
        assertThat(title(ProblemType.N_PLUS_ONE, "select 1", null, null, null)).isEqualTo("Same query repeated");
        assertThat(title(ProblemType.FULL_SCAN, null, null, null, null)).isEqualTo("Search without an index");
    }

    /** DEF-34 (#373): the title named the first table of the query, the evidence another one. */
    @Test
    void titleOfACheckNamesItsOwnSubject() {
        String sql = "select c.id from checks c left join products p on p.id = c.product_id";
        assertThat(title(ProblemType.EAGER_FETCH, sql, null, null, "Check.product"))
                .isEqualTo("Eager association Check.product");
        assertThat(title(ProblemType.IN_MEMORY_PAGINATION, sql, null, null, "Order.customers"))
                .isEqualTo("Pagination in memory of Order.customers");
        assertThat(title(ProblemType.PAGE_COUNT_SCAN, "select count(*) from customers_view", null, null, "orders"))
                .isEqualTo("Page count scans orders");
        assertThat(title(ProblemType.DUPLICATE_INDEX, sql, null, null, "products_id_idx"))
                .isEqualTo("Duplicate index products_id_idx");
        assertThat(title(ProblemType.EAGER_FETCH, sql, null, null, null)).isEqualTo("Eager association");
    }

    /** DEF-40 (#379): four findings had the title "Search without an index: orders". */
    @Test
    void titleOfAFullScanNamesTheFilterAndTheCountQuery() {
        assertThat(title(ProblemType.FULL_SCAN, "select o.id from orders o", "orders", "((status)::text = $1)", null))
                .isEqualTo("Search without an index: orders by status");
        assertThat(title(ProblemType.FULL_SCAN, "select count(o.id) from orders o", "orders", "(status = $1)", null))
                .isEqualTo("Search without an index: orders by status (count)");
        assertThat(title(ProblemType.FULL_SCAN, "select 1", "orders", "((a = 1) AND (b = 2) AND (c = 3))", null))
                .isEqualTo("Search without an index: orders by a, b, ...");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "((status)::text = $1)|status",
            "((status)::text = ANY ('{NEW,\"in progress\"}'::text[]))|status",
            "(is_current AND (NOT deleted))|is_current,deleted",
            "(lower((last_name)::character varying(255)) ~~ 'a''b%'::text)|last_name",
            "((o.parent_id = $1) AND (created_at > '2026-01-01 00:00:00'::timestamp without time zone))"
                    + "|parent_id,created_at",
            "(\"Order\" IS NOT NULL)|Order",
            "(NOT (hashed SubPlan 1))|"})
    void filterColumnsOfThePlan(String filter, String expected) {
        assertThat(ProblemTexts.filterColumns(filter))
                .containsExactlyElementsOf(expected == null ? List.of() : List.of(expected.split(",")));
    }

    @Test
    void summaryUsesTheEvidence() {
        assertThat(ProblemTexts.summary(ProblemType.N_PLUS_ONE, 14, null, null)).isEqualTo("14 repeated queries per request");
        assertThat(ProblemTexts.summary(ProblemType.N_PLUS_ONE, null, null, null)).isEqualTo("Repeated queries (N+1)");
        assertThat(ProblemTexts.summary(ProblemType.N_PLUS_ONE, 14, null, "JOB InvoiceJob.sendPending"))
                .isEqualTo("14 repeated queries per run");
        assertThat(ProblemTexts.summary(ProblemType.FULL_SCAN, null, 100010.4, null)).isEqualTo("about 100,010 rows read");
        assertThat(ProblemTexts.summary(ProblemType.FULL_SCAN, null, null, null)).isEqualTo("Full table scan");
    }

    @Test
    void placeInCodeIsSimpleClassAndMethod() {
        assertThat(ProblemTexts.placeInCode("org.example.OwnerController", "showOwner"))
                .isEqualTo("OwnerController.showOwner()");
        assertThat(ProblemTexts.placeInCode("OwnerController", null)).isEqualTo("OwnerController");
        assertThat(ProblemTexts.placeInCode(null, "showOwner")).isNull();
    }

    /** DEF-82: the statement of these problems is only an example. */
    @Test
    void aProblemOfTheSchemaOrOfASettingHasNoPlaceInCode() {
        assertThat(ProblemTexts.placeInCode(ProblemType.DUPLICATE_INDEX, "OwnerController", "showOwner")).isNull();
        assertThat(ProblemTexts.placeInCode(ProblemType.OPEN_SESSION_IN_VIEW, "OwnerController", "showOwner")).isNull();
        assertThat(ProblemTexts.placeInCode(ProblemType.HELD_CONNECTION, "OwnerController", "showOwner"))
                .isEqualTo("OwnerController.showOwner()");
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
