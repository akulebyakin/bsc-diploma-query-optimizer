package io.github.akulebyakin.qopt.worker.analysis.checks;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.StatementRow;

import org.junit.jupiter.api.Test;

class PlanAndCatalogChecksTest {

    static final String COUNT = "select count(o1_0.id) from owners o1_0 where o1_0.last_name like ? escape ?";
    static final String PAGE = "select o1_0.id,o1_0.last_name from owners o1_0 where o1_0.last_name like ? escape ?"
            + " offset ? rows fetch first ? rows only";
    static final String ALL_VISITS = "select v1_0.id,v1_0.pet_id from visits v1_0";
    static final String INSERT_OWNER = "insert into owners (first_name,last_name) values (?,?)";

    static String seqScanPlan(String relation, double rows, String filter) {
        return "[{\"Plan\": {\"Node Type\": \"Aggregate\", \"Plan Rows\": 1, \"Plans\": [{\"Node Type\": \"Seq Scan\","
                + " \"Schema\": \"public\", \"Relation Name\": \"" + relation + "\", \"Alias\": \"o1_0\","
                + " \"Plan Rows\": " + rows + (filter == null ? "" : ", \"Filter\": \"" + filter + "\"") + "}]}}]";
    }

    static String rootPlan(double rows) {
        return "[{\"Plan\": {\"Node Type\": \"Seq Scan\", \"Relation Name\": \"visits\", \"Plan Rows\": " + rows
                + "}}]";
    }

    static FingerprintGroup group(String endpoint, String sql, long durationNanos) {
        return new FingerprintGroup(StatementFingerprint.of(sql), endpoint, sql, 10, durationNanos,
                StatementRow.Location.UNKNOWN);
    }

    // C07

    @Test
    void countOfAPagedEndpointOverALargeTableIsFound() {
        FingerprintGroup count = group("GET /owners", COUNT, 3_000_000);
        FingerprintGroup page = group("GET /owners", PAGE, 1_000_000);
        StubSession session = new StubSession().table("owners", 100_010);

        List<CheckFinding> findings = new PageCountScanCheck(10_000).check(List.of(count),
                seqScanPlan("owners", 500, "((last_name)::text ~~ '%'::text)"), session,
                Map.of("GET /owners", List.of(count, page)), Map.of("GET /owners", 4_000_000L));

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("PAGE_COUNT_SCAN");
            assertThat(f.shareOfEndpointTime()).isEqualTo(0.75);
            assertThat(Trace.fact(f, "table")).isEqualTo("public.owners");
            assertThat(Trace.fact(f, "table_rows")).isEqualTo("100,010");
            assertThat(Trace.fact(f, "paged_statement")).contains("fetch first");
            assertThat(Trace.fact(f, "advice")).contains("Slice");
        });
    }

    @Test
    void countWithoutAPagedStatementOrOnASmallTableIsNotFound() {
        FingerprintGroup count = group("GET /owners", COUNT, 3_000_000);
        FingerprintGroup page = group("GET /owners", PAGE, 1_000_000);
        String plan = seqScanPlan("owners", 500, null);
        assertThat(new PageCountScanCheck(10_000).check(List.of(count), plan,
                new StubSession().table("owners", 100_010), Map.of("GET /owners", List.of(count)), Map.of()))
                .isEmpty();
        assertThat(new PageCountScanCheck(10_000).check(List.of(count), plan,
                new StubSession().table("owners", 10), Map.of("GET /owners", List.of(count, page)), Map.of()))
                .isEmpty();
        assertThat(new PageCountScanCheck(10_000).check(List.of(page), plan,
                new StubSession().table("owners", 100_010), Map.of("GET /owners", List.of(count, page)), Map.of()))
                .isEmpty();
    }

    // C08

    @Test
    void unpagedSelectWithALargeEstimateIsFound() {
        FingerprintGroup all = group("GET /visits", ALL_VISITS, 2_000_000);
        List<CheckFinding> findings = new UnboundedResultCheck(1000).check(List.of(all), rootPlan(901_592),
                new StubSession(), Map.of(), Map.of());

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("UNBOUNDED_RESULT");
            assertThat(Trace.fact(f, "estimated_rows")).isEqualTo("901,592");
            assertThat(Trace.fact(f, "first_table")).isEqualTo("visits");
            assertThat(Trace.fact(f, "advice")).contains("HHH000104");
        });
    }

    @Test
    void pagedCountedOrSmallResultsAreNotUnbounded() {
        UnboundedResultCheck check = new UnboundedResultCheck(1000);
        assertThat(check.check(List.of(group("GET /visits", ALL_VISITS, 1)), rootPlan(999), new StubSession(),
                Map.of(), Map.of())).isEmpty();
        assertThat(check.check(List.of(group("GET /owners", PAGE, 1)), rootPlan(50_000), new StubSession(),
                Map.of(), Map.of())).isEmpty();
        assertThat(check.check(List.of(group("GET /owners", COUNT, 1)), rootPlan(50_000), new StubSession(),
                Map.of(), Map.of())).isEmpty();
    }

    @Test
    void aFilterThatDependsOnAConstantGivesNoUnboundedResult() {
        // Hibernate writes (1=0) for an empty IN list; the collector stores ? = ?
        for (String where : List.of("?=?", "v.id>? and (?=?)", "(v.id>? and ( ? = ? ))", "v.pet_id=? and false")) {
            assertThat(new UnboundedResultCheck(1000).check(List.of(group("GET /visits", ALL_VISITS + " where " + where,
                    1)), rootPlan(50_000), new StubSession(), Map.of(), Map.of())).as(where).isEmpty();
        }
        for (String where : List.of("v.id>?", "v.pet_id=? or ?=?", "(v.pet_id=? or ?=?) and v.id>?",
                "v.id between ? and ?", "v.id in (select p.id from pets p where ?=?)")) {
            assertThat(new UnboundedResultCheck(1000).check(List.of(group("GET /visits", ALL_VISITS + " where " + where,
                    1)), rootPlan(50_000), new StubSession(), Map.of(), Map.of())).as(where).hasSize(1);
        }
    }

    @Test
    void countedRowsReplaceTheEstimate() {
        UnboundedResultCheck check = new UnboundedResultCheck(1000);
        FingerprintGroup few = counted("JOB VisitJob.remind", 750);
        FingerprintGroup many = counted("GET /visits", 12_000);

        List<CheckFinding> findings = check.check(List.of(few, many), rootPlan(1500), new StubSession(), Map.of(),
                Map.of());

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.endpoint()).isEqualTo("GET /visits");
            assertThat(Trace.fact(f, "rows_read")).isEqualTo("12,000");
        });
        assertThat(check.check(List.of(many), rootPlan(10), new StubSession(), Map.of(), Map.of())).hasSize(1);
    }

    @Test
    void countedRowsCountAlsoWithAConstantFilter() {
        // ? = ? can stand for 1 = 1
        List<CheckFinding> findings = new UnboundedResultCheck(1000).check(
                List.of(counted("GET /visits", ALL_VISITS + " where ?=?", 12_000)), rootPlan(10), new StubSession(),
                Map.of(), Map.of());

        assertThat(findings).hasSize(1);
    }

    private static FingerprintGroup counted(String endpoint, long rows) {
        return counted(endpoint, ALL_VISITS, rows);
    }

    private static FingerprintGroup counted(String endpoint, String sql, long rows) {
        FingerprintGroup g = group(endpoint, sql, 1);
        return new FingerprintGroup(g.fingerprint(), endpoint, g.sql(), 1, 1, g.location(), rows);
    }

    // C09

    @Test
    void secondCopyOfAnIndexIsFoundAndTheFirstIsKept() {
        StubSession session = new StubSession()
                .index("owners", "owners_pkey", true, true, true, "id")
                .index("owners", "owners_last_name_idx", false, false, false, "last_name")
                .index("owners", "owners_last_name_idx1", false, false, false, "last_name")
                .index("owners", "owners_last_name_idx2", false, false, false, "last_name")
                .index("pets", "pets_name_idx", false, false, false, "name");
        List<FingerprintGroup> groups = List.of(group("GET /owners", PAGE, 5_000_000),
                group("POST /owners/new", INSERT_OWNER, 1_000));

        List<CheckFinding> findings = new DuplicateIndexCheck().check(session, groups);

        assertThat(findings).extracting(CheckFinding::subject)
                .containsExactly("public.owners_last_name_idx1", "public.owners_last_name_idx2");
        assertThat(findings).allSatisfy(f -> {
            assertThat(f.type()).isEqualTo("DUPLICATE_INDEX");
            assertThat(f.endpoint()).isNull();
            assertThat(f.sql()).isEqualTo(INSERT_OWNER); // the write is preferred over the more expensive read
            assertThat(Trace.fact(f, "kept_index")).isEqualTo("public.owners_last_name_idx");
            assertThat(Trace.fact(f, "copies")).isEqualTo("3");
            assertThat(Trace.fact(f, "advice")).startsWith("DROP INDEX public.owners_last_name_idx");
        });
    }

    @Test
    void uniqueIndexIsKeptAndAConstraintIndexIsNeverDropped() {
        StubSession session = new StubSession()
                .index("owners", "a_plain", false, false, false, "email")
                .index("owners", "b_unique", false, true, true, "email");
        List<CheckFinding> findings = new DuplicateIndexCheck().check(session,
                List.of(group("GET /owners", PAGE, 1)));
        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.subject()).isEqualTo("public.a_plain");
            assertThat(Trace.fact(f, "kept_index")).isEqualTo("public.b_unique");
            assertThat(f.sql()).isEqualTo(PAGE); // no write observed: the statement that reads the table
        });
    }

    @Test
    void duplicateOnATableNoStatementNamesHasNoFinding() {
        StubSession session = new StubSession()
                .index("specialties", "s1", false, false, false, "name")
                .index("specialties", "s2", false, false, false, "name");
        assertThat(new DuplicateIndexCheck().check(session, List.of(group("GET /owners", PAGE, 1)))).isEmpty();
    }

    @Test
    void aDuplicateNamedAfterAnotherTableSaysSo() {
        StubSession session = new StubSession()
                .index("owners", "owners_pkey", true, true, true, "id")
                .index("owners", "pets_id_idx", false, false, false, "id")
                .index("pets", "pets_pkey", true, true, true, "id");
        assertThat(new DuplicateIndexCheck().check(session, List.of(group("GET /owners", PAGE, 1)))).singleElement()
                .satisfies(f -> {
                    assertThat(f.shareOfEndpointTime()).isNull();
                    assertThat(Trace.fact(f, "named_after")).isEqualTo("pets");
                    assertThat(Trace.fact(f, "advice")).endsWith("which already has this index or has no such column.");
                });
    }

    @Test
    void aDuplicateOnTheWrongTableNamesTheIndexThatIsMissing() {
        StubSession session = new StubSession().table("owners", 10).table("pets", 10)
                .index("owners", "owners_city_idx", false, false, false, "city")
                .index("owners", "pets_city_idx", false, false, false, "city")
                .index("pets", "pets_pkey", true, true, true, "id");
        session.columns.add("city");
        List<FingerprintGroup> groups = List.of(group("GET /owners", PAGE, 1));

        assertThat(new DuplicateIndexCheck().check(session, groups)).singleElement().satisfies(f -> {
            assertThat(f.subject()).isEqualTo("public.pets_city_idx");
            assertThat(Trace.fact(f, DuplicateIndexCheck.MISSING_INDEX))
                    .isEqualTo("CREATE INDEX \"qopt_pets_city_idx\" ON \"public\".\"pets\" (\"city\")");
            assertThat(Trace.fact(f, "advice")).endsWith("which has no such index: create it there.");
        });

        session.columns.clear(); // the other table has no such column
        assertThat(new DuplicateIndexCheck().check(session, groups).getFirst().facts())
                .noneMatch(f -> f.name().equals(DuplicateIndexCheck.MISSING_INDEX));
    }
}
