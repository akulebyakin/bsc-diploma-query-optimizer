package io.github.akulebyakin.qopt.replay.params;

import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.FocusedStatement;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.params.ParameterSynthesizer.Source;
import org.junit.jupiter.api.Test;

import java.sql.Types;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ParameterSynthesizerPlanTest {

    private static final String OWNER_SEARCH = "select o1_0.id from owners o1_0 where o1_0.last_name like ? escape ? "
            + "offset ? rows fetch first ? rows only";

    private static ParamShape text(int index, LengthBucket length, boolean leading, boolean trailing) {
        return new ParamShape(index, "VARCHAR", false, length, leading, trailing);
    }

    private static ParamShape integer(int index) {
        return new ParamShape(index, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false);
    }

    /** Defect E2E-2: pagination values come from the synthesis settings (offset 0, row limit 20), not a refusal. */
    @Test
    void paginationWithoutFixedValueUsesTheConfiguredOffsetAndRowLimit() {
        FocusedStatement st = new FocusedStatement(OWNER_SEARCH,
                List.of(text(1, LengthBucket.UP_TO_8, false, true), integer(2), integer(3)));
        ParameterSynthesizer.Plan plan = ParameterSynthesizer.plan(st, SynthesisConfig.defaults());
        assertThat(plan.sources().subList(1, 3)).containsExactly(new Source.Fixed(0), new Source.Fixed(20));
        assertThat(plan.descriptions().get(1)).isEqualTo("$2: OFFSET: fixed 0 (rowOffset of the synthesis settings;"
                + " the collector records no values)");
        assertThat(plan.descriptions().get(2)).startsWith("$3: FETCH FIRST: fixed 20 (rowLimit");

        SynthesisConfig other = new SynthesisConfig(10, 1, 3, 5, 40, 16);
        assertThat(ParameterSynthesizer.plan(st, other).sources().subList(1, 3))
                .containsExactly(new Source.Fixed(40), new Source.Fixed(5));
        assertThat(ParameterSynthesizer.plan(new FocusedStatement("select * from owners o where o.id = ? limit ?",
                List.of(integer(1), integer(2))), other).sources().get(1)).isEqualTo(new Source.Fixed(5));
        // LIMIT NULL (no limit) is replayed as captured, not with the configured row limit
        ParamShape nullLimit = new ParamShape(2, "INTEGER", true, LengthBucket.NOT_APPLICABLE, false, false);
        assertThat(ParameterSynthesizer.plan(new FocusedStatement("select * from owners o where o.id = ? limit ?",
                List.of(integer(1), nullLimit)), other).sources().get(1)).isEqualTo(new Source.Null(Types.INTEGER));
    }

    /** Defect E2E-2: {@code col = any (?)} is sampled as an array of {@code arrayElements} values. */
    @Test
    void anyArrayIsSampledFromItsColumn() {
        FocusedStatement st = new FocusedStatement("select v1_0.pet_id,v1_0.id from visits v1_0 where v1_0.pet_id = any (?)",
                List.of(new ParamShape(1, "ARRAY", false, LengthBucket.NOT_APPLICABLE, false, false)));
        ParameterSynthesizer.Plan plan = ParameterSynthesizer.plan(st, SynthesisConfig.defaults());
        assertThat(plan.sources()).containsExactly(new Source.Sampled(new ParameterBinding.Column(1,
                new ColumnRef(null, "visits", "pet_id"), ParameterBinding.Operator.ANY, 0), -1));
        assertThat(plan.descriptions().get(0)).isEqualTo("$1: visits.pet_id ANY: array of 16 sampled values"
                + " (arrayElements of the synthesis settings)");
        ParamShape nullArray = new ParamShape(1, "ARRAY", true, LengthBucket.NOT_APPLICABLE, false, false);
        assertThat(ParameterSynthesizer.plan(new FocusedStatement(st.sql(), List.of(nullArray)),
                SynthesisConfig.defaults()).sources()).containsExactly(new Source.Null(Types.ARRAY));
    }

    @Test
    void paginationWithFixedValuesAndPrefixPattern() {
        FocusedStatement st = new FocusedStatement(OWNER_SEARCH,
                List.of(text(1, LengthBucket.UP_TO_8, false, true), integer(2), integer(3)), Map.of(2, 0, 3, 5));
        ParameterSynthesizer.Plan plan = ParameterSynthesizer.plan(st, SynthesisConfig.defaults());
        assertThat(plan.sql()).contains("escape '\\'");
        assertThat(plan.sources().get(0)).isInstanceOfSatisfying(Source.Sampled.class, s -> assertThat(s.likePrefix()).isEqualTo(3));
        assertThat(plan.sources().subList(1, 3)).containsExactly(new Source.Fixed(0), new Source.Fixed(5));
        assertThat(plan.descriptions().get(0)).contains("owners.last_name").contains("prefix of 3 characters");
        assertThat(plan.descriptions().get(1)).contains("fixed value supplied by the caller");
    }

    /**
     * The PetClinic owner list (Hibernate: {@code like ? escape '\' fetch first ? rows only}, two JDBC parameters). The
     * collector before the B12 fix masked {@code '\' fetch first ? rows only} as one {@code ?}, so the page size had no
     * placeholder and the plan was refused for a shape count mismatch; the collector now sends one {@code ?} per
     * parameter and one for the escape literal.
     */
    @Test
    void petClinicOwnerListHasOneShapePerRealPlaceholder() {
        List<ParamShape> shapes = List.of(text(1, LengthBucket.UP_TO_8, false, true), integer(2));
        String collected = "select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone"
                + " from owners o1_0 where o1_0.last_name like ? escape ? fetch first ? rows only";

        assertThat(ColumnInference.infer(collected).bindings()).hasSize(shapes.size());
        ParameterSynthesizer.Plan plan = ParameterSynthesizer.plan(new FocusedStatement(collected, shapes, Map.of(2, 5)),
                SynthesisConfig.defaults());
        assertThat(plan.sql()).endsWith("like ? escape '\\' fetch first ? rows only");
        assertThat(plan.sources().get(0)).isInstanceOf(Source.Sampled.class);
        assertThat(plan.sources().get(1)).isEqualTo(new Source.Fixed(5));
        // without a page size from the caller, the configured row limit is used (defect E2E-2)
        assertThat(ParameterSynthesizer.plan(new FocusedStatement(collected, shapes), SynthesisConfig.defaults())
                .sources().get(1)).isEqualTo(new Source.Fixed(20));

        // rows stored by the earlier collector keep their form and stay refused, with the reason
        String stored = "select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone"
                + " from owners o1_0 where o1_0.last_name like ? escape ?";
        assertThatThrownBy(() -> ParameterSynthesizer.plan(new FocusedStatement(stored, shapes),
                SynthesisConfig.defaults()))
                .isInstanceOf(ReplayRefusedException.class)
                .hasMessageContaining("1 placeholders but 2 parameter shapes");
    }

    @Test
    void placeholderCountMustMatchShapes() {
        // a masked inline literal ("o.city = 'x'" -> "o.city = ?") gives one placeholder more than shapes
        FocusedStatement st = new FocusedStatement("select * from owners o where o.city = ? and o.id = ?", List.of(integer(1)));
        assertThatThrownBy(() -> ParameterSynthesizer.plan(st, SynthesisConfig.defaults()))
                .isInstanceOf(ReplayRefusedException.class)
                .hasMessageContaining("2 placeholders but 1 parameter shapes");
    }

    @Test
    void unresolvedParameterIsRefusedWithReason() {
        FocusedStatement st = new FocusedStatement("select * from owners o where lower(o.last_name) = ?",
                List.of(text(1, LengthBucket.UP_TO_8, false, false)));
        assertThatThrownBy(() -> ParameterSynthesizer.plan(st, SynthesisConfig.defaults()))
                .isInstanceOf(ReplayRefusedException.class)
                .hasMessageContaining("$1 cannot be inferred").hasMessageContaining("lower(o.last_name)");
    }

    @Test
    void leadingWildcardIsRefused() {
        FocusedStatement st = new FocusedStatement("select * from owners o where o.last_name like ?",
                List.of(text(1, LengthBucket.UP_TO_8, true, true)));
        assertThatThrownBy(() -> ParameterSynthesizer.plan(st, SynthesisConfig.defaults()))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("leading wildcard");
    }

    @Test
    void nullShapeIsBoundAsNullAndFixedValueOverridesUnresolved() {
        FocusedStatement st = new FocusedStatement("select * from owners o where o.city = ? and lower(o.city) = ?",
                List.of(new ParamShape(1, "VARCHAR", true, LengthBucket.NOT_APPLICABLE, false, false),
                        text(2, LengthBucket.UP_TO_8, false, false)), Map.of(2, "x"));
        ParameterSynthesizer.Plan plan = ParameterSynthesizer.plan(st, SynthesisConfig.defaults());
        assertThat(plan.sources()).containsExactly(new Source.Null(Types.VARCHAR), new Source.Fixed("x"));
    }

    @Test
    void shapeIndexesMustBeContiguous() {
        FocusedStatement st = new FocusedStatement("select * from owners o where o.id = ?", List.of(integer(2)));
        assertThatThrownBy(() -> ParameterSynthesizer.plan(st, SynthesisConfig.defaults()))
                .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("indexes 1..1");
    }

    @Test
    void digestDependsOnValuesAndOrder() {
        String a = ParameterSynthesizer.digest(new Object[][] {{1, "x"}, {2, "y"}});
        assertThat(ParameterSynthesizer.digest(new Object[][] {{1, "x"}, {2, "y"}})).isEqualTo(a);
        assertThat(ParameterSynthesizer.digest(new Object[][] {{2, "y"}, {1, "x"}})).isNotEqualTo(a);
        assertThat(a).hasSize(64);
    }

    @Test
    void shapesMayArriveInAnyOrder() {
        FocusedStatement st = new FocusedStatement("select * from owners o where o.city = ? and o.id = ?",
                List.of(integer(2), text(1, LengthBucket.UP_TO_8, false, false)));
        ParameterSynthesizer.Plan plan = ParameterSynthesizer.plan(st, SynthesisConfig.defaults());
        assertThat(plan.sources()).hasSize(2).allSatisfy(s -> assertThat(s).isInstanceOf(Source.Sampled.class));
        assertThat(plan.descriptions()).containsExactly("$1: owners.city EQUALS: sampled value",
                "$2: owners.id EQUALS: sampled value");
    }

    @Test
    void digestSeparatesValuesAndSets() {
        // without separators these three would hash the same text "ab"
        String oneValue = ParameterSynthesizer.digest(new Object[][] {{"ab"}});
        String twoValues = ParameterSynthesizer.digest(new Object[][] {{"a", "b"}});
        String twoSets = ParameterSynthesizer.digest(new Object[][] {{"a"}, {"b"}});
        assertThat(oneValue).isNotEqualTo(twoValues).isNotEqualTo(twoSets);
        assertThat(twoValues).isNotEqualTo(twoSets);
        assertThat(oneValue).hasSize(64).matches("[0-9a-f]+");
    }
}
