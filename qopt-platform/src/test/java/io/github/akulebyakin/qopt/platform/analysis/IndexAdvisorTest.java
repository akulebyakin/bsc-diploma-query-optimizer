package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Column;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Index;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Table;
import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Predicate;
import io.github.akulebyakin.qopt.platform.analysis.IndexAdvisor.Advice;
import io.github.akulebyakin.qopt.platform.analysis.IndexAdvisor.LikeShapes;

import org.junit.jupiter.api.Test;

class IndexAdvisorTest {

    static final Table OWNERS = new Table(1, "public", "owners", 20_000);
    static final Index PKEY = new Index("owners_pkey", "btree", true, false, List.of("id"), List.of("int4_ops"));
    static final Index LAST_NAME = new Index("owners_last_name_idx", "btree", true, false, List.of("last_name"),
            List.of("text_ops"));
    static final LikeShapes NO_SHAPES = new LikeShapes(Map.of());

    static Map<String, Column> columns(String collation) {
        Map<String, Column> columns = new LinkedHashMap<>();
        columns.put("id", new Column("id", "integer", null));
        columns.put("last_name", new Column("last_name", "text", collation));
        columns.put("city", new Column("city", "text", collation));
        columns.put("created", new Column("created", "date", null));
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
            assertThat(c.ddl()).isEqualTo("CREATE INDEX qopt_owners_city_created_idx ON public.owners (city, created)");
        });
    }

    @Test
    void prefixLikeUnderNonCCollationGetsTextPatternOpsDespiteThePlainIndex() {
        // PetClinic: owners_last_name_idx (text_ops) exists but cannot serve LIKE 'Abc%' under en_US.utf8
        Advice advice = IndexAdvisor.advise(OWNERS, List.of(new Predicate("last_name", Kind.LIKE, 1)),
                columns("en_US.utf8"), prefixShapes(), List.of(PKEY, LAST_NAME));
        assertThat(advice.candidate()).hasValueSatisfying(c -> assertThat(c.ddl()).isEqualTo(
                "CREATE INDEX qopt_owners_last_name_pattern_idx ON public.owners (last_name text_pattern_ops)"));
    }

    @Test
    void prefixLikeUnderCCollationUsesTheDefaultClassAndIsCoveredByThePlainIndex() {
        Advice advice = IndexAdvisor.advise(OWNERS, List.of(new Predicate("last_name", Kind.LIKE, 1)),
                columns("C"), prefixShapes(), List.of(PKEY, LAST_NAME));
        assertThat(advice.candidate()).isEmpty();
        assertThat(advice.reason()).contains("owners_last_name_idx");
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
    void identifiersAreQuotedWhenNeeded() {
        Table odd = new Table(2, "My Schema", "Order", 1);
        assertThat(IndexAdvisor.ddl(odd, List.of(new IndexAdvisor.IndexColumn("Created At", null))))
                .isEqualTo("CREATE INDEX qopt_order_created_at_idx ON \"My Schema\".\"Order\" (\"Created At\")");
    }
}
