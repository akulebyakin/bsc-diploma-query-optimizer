package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Predicate;

import org.junit.jupiter.api.Test;

/** Recorded EXPLAIN (GENERIC_PLAN, FORMAT JSON) output of PostgreSQL 18.0 (src/test/resources/plans/README.md). */
class PlanParserTest {

    static String fixture(String name) throws IOException {
        try (InputStream in = PlanParserTest.class.getResourceAsStream("/plans/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void nestedSeqScanUnderAggregate() throws IOException {
        List<PlanParser.SeqScan> scans = PlanParser.seqScans(fixture("owners-count-like.json"));
        assertThat(scans).containsExactly(
                new PlanParser.SeqScan(null, "owners", "o1_0", 100, "(last_name ~~ like_escape($1, $2))"));
        assertThat(FilterPredicates.parse(scans.get(0).filter(), "o1_0"))
                .containsExactly(new Predicate("last_name", Kind.LIKE, 1));
    }

    @Test
    void indexScansAreNotReportedAndSmallTablesAreStillListed() throws IOException {
        // pets by owner uses the pets_owner_id index; only the 6-row types table is scanned sequentially
        assertThat(PlanParser.seqScans(fixture("pets-by-owner.json")))
                .singleElement()
                .satisfies(s -> {
                    assertThat(s.relation()).isEqualTo("types");
                    assertThat(s.filter()).isNull();
                });
    }

    @Test
    void verbosePlanWithPrefixLiteralGivesSchemaAndAConstantPattern() throws IOException {
        // the planning SQL of the PetClinic count statement: prefix parameter as 'a%', ESCAPE ? as the backslash
        List<PlanParser.SeqScan> scans = PlanParser.seqScans(fixture("owners-count-prefix-verbose.json"));
        assertThat(scans).singleElement().satisfies(s -> {
            assertThat(s.schema()).isEqualTo("public");
            assertThat(s.filter()).isEqualTo("(o1_0.last_name ~~ 'a%'::text)");
            assertThat(FilterPredicates.parse(s.filter(), s.alias()))
                    .containsExactly(new Predicate("last_name", Kind.LIKE, 0, "a%"));
        });
    }

    @Test
    void scanInsideAJoin() throws IOException {
        List<PlanParser.SeqScan> scans = PlanParser.seqScans(fixture("owners-join-pets.json"));
        assertThat(scans).singleElement().satisfies(s -> {
            assertThat(s.relation()).isEqualTo("owners");
            assertThat(s.alias()).isEqualTo("o");
            assertThat(FilterPredicates.parse(s.filter(), s.alias()))
                    .containsExactly(new Predicate("city", Kind.EQUALITY, 1));
        });
    }

    @Test
    void nullPlanAndNullFieldsAreTolerated() {
        assertThat(PlanParser.seqScans("[{\"Plan\": null}, {}]")).isEmpty();
        assertThat(PlanParser.seqScans("[{\"Plan\": {\"Node Type\": \"Seq Scan\", \"Relation Name\": \"t\","
                + " \"Alias\": null, \"Filter\": null, \"Plan Rows\": 7}}]"))
                .containsExactly(new PlanParser.SeqScan(null, "t", null, 7, null));
        // a scan of a function or CTE has no relation name
        assertThat(PlanParser.seqScans("[{\"Plan\": {\"Node Type\": \"Seq Scan\", \"Relation Name\": null}}]"))
                .isEmpty();
    }
}
