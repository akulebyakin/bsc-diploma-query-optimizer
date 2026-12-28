package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Column;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Index;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Table;
import io.github.akulebyakin.qopt.worker.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.worker.analysis.FilterPredicates.Predicate;
import io.github.akulebyakin.qopt.worker.analysis.IndexAdvisor.Advice;
import io.github.akulebyakin.qopt.worker.analysis.IndexAdvisor.LikeShapes;

import org.junit.jupiter.api.Test;

class IndexAdvisorTest {

    static final Table OWNERS = new Table(1, "public", "owners", 20_000);
    static final Index PKEY = new Index("owners_pkey", "btree", true, false, List.of("id"), List.of("int4_ops"));
    static final Index LAST_NAME = new Index("owners_last_name_idx", "btree", true, false, List.of("last_name"),
            List.of("text_ops"));
    static final LikeShapes NO_SHAPES = new LikeShapes(Map.of());

    /** libc collation {@code locale}, or {@code "icu:..."} / {@code "builtin:..."} for the other providers. */
    static Map<String, Column> columns(String collation) {
        String provider = collation.startsWith("icu:") ? "i" : collation.startsWith("builtin:") ? "b" : "c";
        String locale = collation.substring(collation.indexOf(':') + 1);
        Map<String, Column> columns = new LinkedHashMap<>();
        columns.put("id", new Column("id", "int4", null, null));
        columns.put("last_name", new Column("last_name", "text", provider, locale));
        columns.put("city", new Column("city", "text", provider, locale));
        columns.put("created", new Column("created", "date", null, null));
        columns.put("code", new Column("code", "bpchar", provider, locale));
        columns.put("email", new Column("email", "varchar", provider, locale));
        columns.put("nick", new Column("nick", "citext", provider, locale));
        return columns;
    }

    /** param 1: 3 of 4 executions prefix-shaped ('Abc%'), one empty search ('%', leading wildcard). */
    static LikeShapes prefixShapes() {
        return new LikeShapes(Map.of(1, new long[] {3, 4}));
    }

    @Test
    void equalityColumnsComeBeforeTheRangeColumn() {
        Advice advice = IndexAdvisor.advise(OWNERS, List.of(
                        new Predicate("created", Kind.RANGE, 1),
                        new Predicate("city", Kind.EQUALITY, 2),
                        new Predicate("id", Kind.RANGE, 3)),
                columns("en_US.utf8"), NO_SHAPES, List.of(PKEY, LAST_NAME));
        assertThat(advice.candidate()).hasValueSatisfying(c -> {
            assertThat(c.equalityColumns()).isEqualTo(1);
            // only the first range column: a btree uses one range column for its index condition
            assertThat(c.ddl()).isEqualTo("CREATE INDEX \"qopt_owners_city_created_idx\" ON \"public\".\"owners\" (\"city\", \"created\")");
        });
    }

    @Test
    void prefixLikeUnderNonCCollationGetsTextPatternOpsDespiteThePlainIndex() {
        // PetClinic: owners_last_name_idx (text_ops) exists but cannot serve LIKE 'Abc%' under en_US.utf8
        Advice advice = IndexAdvisor.advise(OWNERS, List.of(new Predicate("last_name", Kind.LIKE, 1)),
                columns("en_US.utf8"), prefixShapes(), List.of(PKEY, LAST_NAME));
        assertThat(advice.candidate()).hasValueSatisfying(c -> assertThat(c.ddl()).isEqualTo(
                "CREATE INDEX \"qopt_owners_last_name_pattern_idx\" ON \"public\".\"owners\""
                        + " (\"last_name\" text_pattern_ops)"));
    }

    @Test
    void prefixLikeUnderCCollationUsesTheDefaultClassAndIsCoveredByThePlainIndex() {
        Advice advice = IndexAdvisor.advise(OWNERS, List.of(new Predicate("last_name", Kind.LIKE, 1)),
                columns("C"), prefixShapes(), List.of(PKEY, LAST_NAME));
        assertThat(advice.candidate()).isEmpty();
        assertThat(advice.reason()).contains("owners_last_name_idx");
    }

    @Test
    void patternOperatorClassFollowsTheColumnTypeAndCitextIsSkipped() {
        assertThat(IndexAdvisor.advise(OWNERS, List.of(new Predicate("code", Kind.LIKE, 1)), columns("en_US.utf8"),
                prefixShapes(), List.of()).candidate().orElseThrow().ddl()).endsWith("(\"code\" bpchar_pattern_ops)");
        assertThat(IndexAdvisor.advise(OWNERS, List.of(new Predicate("email", Kind.LIKE, 1)), columns("en_US.utf8"),
                prefixShapes(), List.of()).candidate().orElseThrow().ddl()).endsWith("(\"email\" varchar_pattern_ops)");
        Advice citext = IndexAdvisor.advise(OWNERS, List.of(new Predicate("nick", Kind.LIKE, 1)),
                columns("en_US.utf8"), prefixShapes(), List.of());
        assertThat(citext.candidate()).isEmpty();
        assertThat(citext.reason()).contains("citext");
    }

    @Test
    void collationProviders() {
        List<Predicate> like = List.of(new Predicate("last_name", Kind.LIKE, 1));
        // builtin provider sorts by code point: the default class serves a prefix LIKE
        assertThat(IndexAdvisor.advise(OWNERS, like, columns("builtin:C.UTF-8"), prefixShapes(), List.of())
                .candidate().orElseThrow().columns().get(0).opclass()).isNull();
        // ICU never sorts by bytes
        assertThat(IndexAdvisor.advise(OWNERS, like, columns("icu:en-US"), prefixShapes(), List.of())
                .candidate().orElseThrow().columns().get(0).opclass()).isEqualTo("text_pattern_ops");
        // libc C.UTF-8 is not treated as C
        assertThat(IndexAdvisor.advise(OWNERS, like, columns("C.UTF-8"), prefixShapes(), List.of())
                .candidate().orElseThrow().columns().get(0).opclass()).isEqualTo("text_pattern_ops");
    }

    @Test
    void constantPrefixPatternFromThePlanningLiteral() {
        assertThat(IndexAdvisor.advise(OWNERS, List.of(new Predicate("last_name", Kind.LIKE, 0, "a%")),
                columns("en_US.utf8"), NO_SHAPES, List.of(LAST_NAME)).candidate()).isPresent();
        assertThat(IndexAdvisor.advise(OWNERS, List.of(new Predicate("last_name", Kind.LIKE, 0, "%a")),
                columns("en_US.utf8"), NO_SHAPES, List.of(LAST_NAME)).candidate()).isEmpty();
    }

    @Test
    void likeWithoutPrefixShapeIsNotIndexed() {
        LikeShapes onlyContains = new LikeShapes(Map.of(1, new long[] {0, 5}));
        Advice advice = IndexAdvisor.advise(OWNERS, List.of(new Predicate("last_name", Kind.LIKE, 1)),
                columns("en_US.utf8"), onlyContains, List.of(PKEY));
        assertThat(advice.candidate()).isEmpty();
        assertThat(advice.reason()).startsWith("no equality");
    }

    @Test
    void aContainsSearchIsNamedAsALeadingWildcardThatNoBTreeIndexServes() {
        // project D3 of the PetClinic test: findByLastNameContaining binds '%value%' (leading and trailing wildcard)
        LikeShapes contains = new LikeShapes(Map.of(1, new long[] {0, 5, 5}));
        Advice advice = IndexAdvisor.advise(OWNERS, List.of(new Predicate("last_name", Kind.LIKE, 1)),
                columns("en_US.utf8"), contains, List.of(PKEY));
        assertThat(advice.candidate()).isEmpty();
        assertThat(advice.reason())
                .isEqualTo("a pattern with a leading wildcard (LIKE '%...') on last_name cannot use a B-tree index");
    }

    @Test
    void aPrefixExecutionWinsOverLeadingWildcardsOfOtherExecutions() {
        LikeShapes mixed = new LikeShapes(Map.of(1, new long[] {2, 5, 3}));
        Advice advice = IndexAdvisor.advise(OWNERS, List.of(new Predicate("last_name", Kind.LIKE, 1)),
                columns("en_US.utf8"), mixed, List.of(PKEY));
        assertThat(advice.candidate()).isPresent();
    }

    @Test
    void existingIndexCoveringTheColumnsIsSkipped() {
        Index pattern = new Index("owners_last_name_pattern", "btree", true, false, List.of("last_name", "city"),
                List.of("text_pattern_ops", "text_ops"));
        assertThat(IndexAdvisor.advise(OWNERS, List.of(new Predicate("last_name", Kind.LIKE, 1)),
                columns("en_US.utf8"), prefixShapes(), List.of(LAST_NAME, pattern)).candidate()).isEmpty();

        Index cityCreated = new Index("i", "btree", true, false, List.of("city", "created", "id"),
                List.of("text_ops", "date_ops", "int4_ops"));
        assertThat(IndexAdvisor.advise(OWNERS, List.of(new Predicate("created", Kind.RANGE, 1),
                        new Predicate("city", Kind.EQUALITY, 2)), columns("en_US.utf8"), NO_SHAPES,
                List.of(cityCreated)).candidate()).isEmpty();
    }

    @Test
    void indexesThatDoNotCoverAreIgnored() {
        List<Predicate> cityAndCreated = List.of(new Predicate("city", Kind.EQUALITY, 1),
                new Predicate("created", Kind.RANGE, 2));
        List<Index> notCovering = List.of(
                new Index("wrong_order", "btree", true, false, List.of("created", "city"), List.of("date_ops", "text_ops")),
                new Index("partial", "btree", true, true, List.of("city", "created"), List.of("text_ops", "date_ops")),
                new Index("invalid", "btree", false, false, List.of("city", "created"), List.of("text_ops", "date_ops")),
                new Index("hash", "hash", true, false, List.of("city"), List.of("text_ops")),
                new Index("expression", "btree", true, false, java.util.Arrays.asList(null, "created"),
                        List.of("text_ops", "date_ops")));
        assertThat(IndexAdvisor.advise(OWNERS, cityAndCreated, columns("en_US.utf8"), NO_SHAPES, notCovering)
                .candidate()).isPresent();
    }

    @Test
    void unknownColumnsAndEmptyFiltersGiveNoCandidate() {
        assertThat(IndexAdvisor.advise(OWNERS, List.of(new Predicate("nope", Kind.EQUALITY, 1)),
                columns("en_US.utf8"), NO_SHAPES, List.of()).candidate()).isEmpty();
        assertThat(IndexAdvisor.advise(OWNERS, List.of(), columns("en_US.utf8"), NO_SHAPES, List.of()).candidate())
                .isEmpty();
    }

    @Test
    void identifiersAreAlwaysQuoted() {
        Table odd = new Table(2, "My Schema", "Order", 1);
        assertThat(IndexAdvisor.ddl(odd, List.of(new IndexAdvisor.IndexColumn("Created At", null))))
                .isEqualTo("CREATE INDEX \"qopt_order_created_at_idx\" ON \"My Schema\".\"Order\" (\"Created At\")");
        assertThat(IndexAdvisor.ddl(new Table(3, "public", "user", 1), List.of(new IndexAdvisor.IndexColumn("order", null))))
                .isEqualTo("CREATE INDEX \"qopt_user_order_idx\" ON \"public\".\"user\" (\"order\")");
    }

    @Test
    void longIndexNamesStayUniqueWithin63Characters() {
        Table t = new Table(4, "public", "a_rather_long_table_name_for_testing", 1);
        String first = IndexAdvisor.ddl(t, List.of(new IndexAdvisor.IndexColumn("customer_reference_one", null),
                new IndexAdvisor.IndexColumn("created_at", null)));
        String second = IndexAdvisor.ddl(t, List.of(new IndexAdvisor.IndexColumn("customer_reference_one", null),
                new IndexAdvisor.IndexColumn("created_on", null)));
        String firstName = first.split("\"")[1];
        String secondName = second.split("\"")[1];
        assertThat(firstName).hasSize(63).isNotEqualTo(secondName);
        assertThat(secondName).hasSize(63);
    }

    @Test
    void reasonForAPrefixLikeWithoutPatternClassNamesTheType() {
        Map<String, Column> cols = new LinkedHashMap<>(columns("en_US.utf8"));
        cols.put("label", new Column("label", "name", "c", "en_US.utf8"));
        Advice name = IndexAdvisor.advise(OWNERS, List.of(new Predicate("label", Kind.LIKE, 1)), cols,
                prefixShapes(), List.of());
        assertThat(name.reason()).isEqualTo("prefix LIKE on label of type name has no pattern operator class");
        Advice citext = IndexAdvisor.advise(OWNERS, List.of(new Predicate("nick", Kind.LIKE, 1)), cols,
                prefixShapes(), List.of());
        assertThat(citext.reason()).isEqualTo("prefix LIKE on nick of type citext has no pattern operator class"
                + " (citext compares case-insensitively)");
        // an equality column still gives a candidate; the skipped LIKE stays as the reason
        Advice withEquality = IndexAdvisor.advise(OWNERS, List.of(new Predicate("nick", Kind.LIKE, 1),
                new Predicate("city", Kind.EQUALITY, 2)), cols, prefixShapes(), List.of());
        assertThat(withEquality.candidate()).isPresent();
        assertThat(withEquality.reason()).startsWith("prefix LIKE on nick");
    }

    @Test
    void aColumnComparedForEqualityIsNotAlsoTheRangeColumn() {
        Advice advice = IndexAdvisor.advise(OWNERS, List.of(new Predicate("city", Kind.RANGE, 1),
                new Predicate("city", Kind.EQUALITY, 2)), columns("en_US.utf8"), NO_SHAPES, List.of());
        assertThat(advice.candidate()).hasValueSatisfying(c -> {
            assertThat(c.columns()).containsExactly(new IndexAdvisor.IndexColumn("city", null));
            assertThat(c.equalityColumns()).isEqualTo(1);
        });
    }

    @Test
    void anIndexWithFewerColumnsDoesNotCoverButALongerOneWithTheSameLeadingColumnsDoes() {
        List<Predicate> cityAndCreated = List.of(new Predicate("city", Kind.EQUALITY, 1),
                new Predicate("created", Kind.RANGE, 2));
        Index cityOnly = new Index("city_only", "btree", true, false, List.of("city"), List.of("text_ops"));
        assertThat(IndexAdvisor.advise(OWNERS, cityAndCreated, columns("en_US.utf8"), NO_SHAPES, List.of(cityOnly))
                .candidate()).isPresent();

        // equality-only candidate (city): an index (city, id) already serves it
        Index cityId = new Index("city_id", "btree", true, false, List.of("city", "id"),
                List.of("text_ops", "int4_ops"));
        Advice covered = IndexAdvisor.advise(OWNERS, List.of(new Predicate("city", Kind.EQUALITY, 1)),
                columns("en_US.utf8"), NO_SHAPES, List.of(cityId));
        assertThat(covered.candidate()).isEmpty();
        assertThat(covered.reason()).isEqualTo("existing index city_id already covers the columns");
        // a plain range column is not served by a pattern operator class (no < or > operators)
        Index cityCreatedPattern = new Index("p", "btree", true, false, List.of("city", "created"),
                List.of("text_ops", "text_pattern_ops"));
        assertThat(IndexAdvisor.covers(cityCreatedPattern, List.of(new IndexAdvisor.IndexColumn("city", null),
                new IndexAdvisor.IndexColumn("created", null)), 1)).isFalse();
    }

    @Test
    void indexNameOfExactly63CharactersIsKeptAndOneMoreIsCut() {
        // "qopt_" (5) + table + "_c" (2) + "_idx" (4) = 63 for a table name of 52 characters
        String table52 = "t".repeat(52);
        String kept = IndexAdvisor.ddl(new Table(1, "public", table52, 1),
                List.of(new IndexAdvisor.IndexColumn("c", null))).split("\"")[1];
        assertThat(kept).isEqualTo("qopt_" + table52 + "_c_idx").hasSize(63);
        String cut = IndexAdvisor.ddl(new Table(1, "public", table52 + "t", 1),
                List.of(new IndexAdvisor.IndexColumn("c", null))).split("\"")[1];
        String full = "qopt_" + table52 + "t_c_idx";
        assertThat(cut).hasSize(63).isEqualTo(full.substring(0, 54) + "_" + StatementFingerprint.sha256(full).substring(0, 8));
    }

    // a filter that converts the column

    private static final Table ORDERS = new Table(2, "public", "orders", 20_000);
    private static final Index STATUS = new Index("orders_status_idx", "btree", true, false, List.of("status"),
            List.of("enum_ops"));

    private static Advice cast(Column column, String castType, double matchingRows) {
        return IndexAdvisor.advise(ORDERS, List.of(new Predicate(column.name(), Kind.EQUALITY, 1, null, castType)),
                Map.of(column.name(), column), NO_SHAPES, List.of(STATUS), matchingRows);
    }

    @Test
    void anIndexOnAConvertedEnumColumnIsNotCalledCovering() {
        Advice advice = cast(new Column("status", "visit_state", null, null, true), "text", 5_000);
        assertThat(advice.candidate()).isEmpty();
        assertThat(advice.reason()).isEqualTo("the filter converts status from visit_state to text, so index"
                + " orders_status_idx cannot be used. Compare status without the conversion: bind the parameter as"
                + " visit_state (Hibernate: @JdbcTypeCode(SqlTypes.NAMED_ENUM) on the attribute)");
    }

    @Test
    void aConvertedNumberHintsAtAnExpressionIndex() {
        assertThat(cast(new Column("number", "int8", null, null), "text", 1).reason())
                .contains("an index on number cannot be used").endsWith("create an index on ((number)::text)");
    }

    @Test
    void aCastThatKeepsTheIndexUsableIsNotAConversion() {
        // PostgreSQL prints (email)::text for every comparison of a varchar column
        assertThat(cast(new Column("status", "varchar", "c", "en_US.utf8"), "text", 1).reason())
                .isEqualTo("existing index orders_status_idx already covers the columns");
    }

    // a condition that keeps a large part of the table

    @Test
    void noIndexWhenALargePartOfTheTableMatches() {
        Column current = new Column("is_current", "bool", null, null);
        assertThat(cast(current, null, 10_000).reason()).contains("about 50% of the table matches")
                .contains("partial index");
        assertThat(cast(current, null, 5_000).candidate()).as("the limit itself").isEmpty();
        assertThat(cast(current, null, 4_999).candidate()).isPresent();
        assertThat(cast(current, null, 0).candidate()).as("no estimate").isPresent();
    }

    @Test
    void theEstimateOfARangeWithAParameterIsNotTrusted() {
        assertThat(IndexAdvisor.advise(OWNERS, List.of(new Predicate("created", Kind.RANGE, 1)), columns("C"),
                NO_SHAPES, List.of(), 6_667).candidate()).isPresent();
    }

    /** The estimate for a parameter is an average; the value itself is never collected (ADR 0004, ADR 0105). */
    @Test
    void unevenValuesNameThePartialIndexForARareOne() {
        Column uneven = new Column("status", "visit_state", null, null, true, List.of(),
                new Column.Shares(0.9, 0.02));
        Advice advice = cast(uneven, null, 10_000);
        assertThat(advice.candidate()).isEmpty();
        assertThat(advice.reason()).isEqualTo("about 50% of the table matches the condition on status on average. qopt"
                + " does not see which value the query looks for: the most common one fills 90% of the table, the rarest"
                + " 2.0%. For a rare value create a partial index: CREATE INDEX ON \"public\".\"orders\" (\"status\")"
                + " WHERE \"status\" = <value>. For the most common one no index helps");

        Column even = new Column("status", "visit_state", null, null, true, List.of(), new Column.Shares(0.5, 0.5));
        assertThat(cast(even, null, 10_000).reason()).endsWith("not be faster than reading the table");
    }

    /** One change without the other makes PostgreSQL refuse the query. */
    @Test
    void anImplicitCastAndTheParameterAreChangedTogether() {
        Column status = new Column("status", "visit_state", null, null, true, List.of("visit_state AS text"));
        assertThat(cast(status, "text", 1).reason()).contains("Two changes in one release")
                .contains("DROP CAST (visit_state AS text)").contains("NAMED_ENUM");
    }
}
