package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Column;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Index;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Table;
import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Predicate;
import io.github.akulebyakin.qopt.platform.analysis.IndexAdvisor.Advice;
import io.github.akulebyakin.qopt.platform.analysis.IndexAdvisor.IndexCandidate;
import io.github.akulebyakin.qopt.platform.analysis.IndexAdvisor.IndexColumn;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Properties of the US3.1 index derivation ({@link IndexAdvisor}) on generated filter predicates over the PetClinic
 * {@code owners} columns of {@link IndexAdvisorTest}, under a byte-ordered and a linguistic collation.
 */
class IndexAdvisorPropertiesTest {

    private static final String SEED = "20261124";
    private static final Table OWNERS = IndexAdvisorTest.OWNERS;
    private static final IndexAdvisor.LikeShapes PREFIX_EVERYWHERE = new IndexAdvisor.LikeShapes(Map.of(
            1, new long[] {1, 1}, 2, new long[] {1, 1}, 3, new long[] {1, 1}, 4, new long[] {1, 1},
            5, new long[] {1, 1}, 6, new long[] {1, 1}));

    @Provide
    Arbitrary<List<Predicate>> filters() {
        Arbitrary<Predicate> p = Combinators.combine(
                        Arbitraries.of("id", "last_name", "city", "created", "code", "email", "nick", "unknown"),
                        Arbitraries.of(Kind.values()), Arbitraries.integers().between(1, 6))
                .as(Predicate::new);
        return p.list().ofMinSize(0).ofMaxSize(6);
    }

    @Provide
    Arbitrary<Map<String, Column>> catalogs() {
        return Arbitraries.of("en_US.utf8", "C", "icu:en-US", "builtin:C.UTF-8").map(IndexAdvisorTest::columns);
    }

    @Property(seed = SEED, tries = 400)
    void candidateHasTheKnownEqualityColumnsFirstThenAtMostOneRangeColumn(
            @ForAll("filters") List<Predicate> filter, @ForAll("catalogs") Map<String, Column> columns) {
        Advice advice = IndexAdvisor.advise(OWNERS, filter, columns, PREFIX_EVERYWHERE, List.of());

        Set<String> equality = new LinkedHashSet<>();
        filter.stream().filter(p -> p.kind() == Kind.EQUALITY && columns.containsKey(p.column()))
                .forEach(p -> equality.add(p.column()));
        if (advice.candidate().isEmpty()) {
            assertThat(equality).isEmpty();
            assertThat(advice.reason()).isNotBlank();
            return;
        }
        IndexCandidate c = advice.candidate().get();
        assertThat(c.equalityColumns()).isEqualTo(equality.size());
        assertThat(c.columns().subList(0, equality.size())).extracting(IndexColumn::name)
                .containsExactlyElementsOf(equality);
        assertThat(c.columns().size() - equality.size()).isBetween(0, 1);
        assertThat(c.columns()).extracting(IndexColumn::name).doesNotHaveDuplicates()
                .allSatisfy(name -> assertThat(columns).containsKey(name));
        // equality columns use the default operator class; only the trailing range column may use a pattern class
        assertThat(c.columns().subList(0, equality.size())).allSatisfy(col -> assertThat(col.opclass()).isNull());
        String indexName = c.ddl().split("\"")[1];
        assertThat(indexName).hasSizeLessThanOrEqualTo(63).matches("[a-z0-9_]+");
    }

    @Property(seed = SEED, tries = 400)
    void anIndexOnTheCandidateColumnsCoversItAndSuppressesTheAdvice(
            @ForAll("filters") List<Predicate> filter, @ForAll("catalogs") Map<String, Column> columns,
            @ForAll long seed) {
        Advice advice = IndexAdvisor.advise(OWNERS, filter, columns, PREFIX_EVERYWHERE, List.of());
        if (advice.candidate().isEmpty()) {
            return;
        }
        IndexCandidate c = advice.candidate().get();
        // the same columns, equality part in any order, followed by an unrelated column
        List<String> names = new ArrayList<>();
        List<String> opclasses = new ArrayList<>();
        List<IndexColumn> eq = new ArrayList<>(c.columns().subList(0, c.equalityColumns()));
        Collections.shuffle(eq, new Random(seed));
        eq.forEach(col -> {
            names.add(col.name());
            opclasses.add("default_ops");
        });
        c.columns().subList(c.equalityColumns(), c.columns().size()).forEach(col -> {
            names.add(col.name());
            opclasses.add(col.opclass() == null ? "default_ops" : col.opclass());
        });
        names.add("extra");
        opclasses.add("default_ops");
        Index existing = new Index("existing", "btree", true, false, names, opclasses);

        Advice again = IndexAdvisor.advise(OWNERS, filter, columns, PREFIX_EVERYWHERE, List.of(existing));
        assertThat(again.candidate()).isEmpty();
        assertThat(again.reason()).isEqualTo("existing index existing already covers the columns");
        // a partial or invalid copy of it does not count
        assertThat(IndexAdvisor.advise(OWNERS, filter, columns, PREFIX_EVERYWHERE, List.of(
                new Index("p", "btree", true, true, names, opclasses),
                new Index("i", "btree", false, false, names, opclasses))).candidate()).contains(c);
    }

    @Property(seed = SEED, tries = 200)
    void orderOfEqualityPredicatesChangesOnlyTheOrderOfTheEqualityColumns(
            @ForAll("filters") List<Predicate> filter, @ForAll("catalogs") Map<String, Column> columns,
            @ForAll long seed) {
        List<Predicate> equalities = filter.stream().filter(p -> p.kind() == Kind.EQUALITY).toList();
        List<Predicate> shuffled = new ArrayList<>(equalities);
        Collections.shuffle(shuffled, new Random(seed));
        List<Predicate> others = filter.stream().filter(p -> p.kind() != Kind.EQUALITY).toList();
        List<Predicate> a = new ArrayList<>(equalities);
        a.addAll(others);
        List<Predicate> b = new ArrayList<>(shuffled);
        b.addAll(others);

        Advice first = IndexAdvisor.advise(OWNERS, a, columns, PREFIX_EVERYWHERE, List.of());
        Advice second = IndexAdvisor.advise(OWNERS, b, columns, PREFIX_EVERYWHERE, List.of());
        assertThat(second.candidate().isPresent()).isEqualTo(first.candidate().isPresent());
        first.candidate().ifPresent(c -> {
            IndexCandidate d = second.candidate().orElseThrow();
            assertThat(d.equalityColumns()).isEqualTo(c.equalityColumns());
            assertThat(d.columns()).containsExactlyInAnyOrderElementsOf(c.columns());
            assertThat(d.columns().subList(c.equalityColumns(), d.columns().size()))
                    .isEqualTo(c.columns().subList(c.equalityColumns(), c.columns().size()));
        });
    }
}
