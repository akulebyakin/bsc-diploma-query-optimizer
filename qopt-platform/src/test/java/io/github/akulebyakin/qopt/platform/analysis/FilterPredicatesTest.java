package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Predicate;

import org.junit.jupiter.api.Test;

class FilterPredicatesTest {

    @Test
    void conjunctionOfEqualityAndRange() {
        assertThat(FilterPredicates.parse("((visit_date >= $1) AND (description = $2))", "v")).containsExactly(
                new Predicate("visit_date", Kind.RANGE, 1),
                new Predicate("description", Kind.EQUALITY, 2));
    }

    @Test
    void castsQualifiersConstantsAndQuotedIdentifiers() {
        assertThat(FilterPredicates.parse("(((last_name)::text ~~ $1) AND (o.city = 'Madison'::text)"
                + " AND (\"Weird Col\" < 5))", "o")).containsExactly(
                new Predicate("last_name", Kind.LIKE, 1),
                new Predicate("city", Kind.EQUALITY, 0, "Madison"),
                new Predicate("Weird Col", Kind.RANGE, 0, "5"));
    }

    @Test
    void unsupportedTermsAreLeftOut() {
        // column comparison, other alias, not-equal, ILIKE, IS NULL
        assertThat(FilterPredicates.parse("((a = b) AND (x.c = $1) AND (d <> $2) AND (e ~~* $3) AND (f IS NULL)"
                + " AND (g > $4))", "t")).containsExactly(new Predicate("g", Kind.RANGE, 4));
    }

    @Test
    void prefixPatternConstants() {
        assertThat(FilterPredicates.parse("(o.last_name ~~ 'O''Br%'::text)", "o")).singleElement()
                .satisfies(p -> {
                    assertThat(p.constant()).isEqualTo("O'Br%");
                    assertThat(p.prefixPatternConstant()).isTrue();
                });
        assertThat(FilterPredicates.parse("(last_name ~~ '%son'::text)", "o").get(0).prefixPatternConstant()).isFalse();
        assertThat(FilterPredicates.parse("(last_name ~~ $1)", "o").get(0).prefixPatternConstant()).isFalse();
    }

    @Test
    void disjunctionGivesNothing() {
        assertThat(FilterPredicates.parse("((a = $1) OR (b = $2))", "t")).isEmpty();
        assertThat(FilterPredicates.parse("((c = $3) AND ((a = $1) OR (b = $2)))", "t")).isEmpty();
        assertThat(FilterPredicates.parse(null, "t")).isEmpty();
    }

    @Test
    void literalContainingKeywordsDoesNotSplit() {
        assertThat(FilterPredicates.parse("((name = 'x AND y OR z'::text) AND (id > $1))", "t")).containsExactly(
                new Predicate("name", Kind.EQUALITY, 0, "x AND y OR z"),
                new Predicate("id", Kind.RANGE, 1));
    }

    @Test
    void parenthesesInsideALiteralDoNotEndTheExpression() {
        assertThat(FilterPredicates.parse("(name = ')'::text)", "t")).containsExactly(
                new Predicate("name", Kind.EQUALITY, 0, ")"));
        assertThat(FilterPredicates.parse("((name = '(x'::text) AND (id = $1))", "t")).containsExactly(
                new Predicate("name", Kind.EQUALITY, 0, "(x"), new Predicate("id", Kind.EQUALITY, 1));
        assertThat(FilterPredicates.stripParens("(a) AND (b)")).isEqualTo("(a) AND (b)");
        assertThat(FilterPredicates.stripParens("((a = 1))")).isEqualTo("a = 1");
    }
}
