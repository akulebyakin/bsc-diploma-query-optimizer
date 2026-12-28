package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.worker.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.worker.analysis.FilterPredicates.Predicate;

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
                new Predicate("last_name", Kind.LIKE, 1, null, "text"),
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
        assertThat(FilterPredicates.hasAlternatives("((a = $1) OR (b = $2))")).isTrue();
        assertThat(FilterPredicates.parse(null, "t")).isEmpty();
    }

    /** Rows must pass every term of an AND, so the terms without OR are enough for an index (ADR 0105). */
    @Test
    void aDisjunctionInsideAConjunctionLeavesTheOtherTerms() {
        String filter = "((c = $3) AND ((a = $1) OR (b = $2)) AND (d > $4))";
        assertThat(FilterPredicates.parse(filter, "t")).containsExactly(new Predicate("c", Kind.EQUALITY, 3),
                new Predicate("d", Kind.RANGE, 4));
        assertThat(FilterPredicates.hasAlternatives(filter)).isTrue();
        assertThat(FilterPredicates.hasAlternatives("((c = $3) AND (name = 'x OR y'::text))")).isFalse();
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

    @Test
    void longStringConstantAndQuotedIdentifierDoNotOverflowTheStack() {
        // rule S5998 of the SonarQube gate (step B15): the alternation inside a repeated group recursed per character
        String constant = "x".repeat(100_000);
        String column = "c".repeat(100_000);
        assertThat(FilterPredicates.parse("((\"" + column + "\" = '" + constant + "'::text))", "t")).containsExactly(
                new Predicate(column, Kind.EQUALITY, 0, constant));
    }

    @Test
    void theConversionOfTheColumnIsKept() {
        assertThat(FilterPredicates.parse("((status)::text = $1)", "o")).singleElement()
                .satisfies(p -> assertThat(p.castType()).isEqualTo("text"));
        assertThat(FilterPredicates.parse("(((email)::character varying(20))::text = $1)", "o")).isEmpty();
        assertThat(FilterPredicates.parse("(status = ($1)::visit_state)", "o")).singleElement()
                .satisfies(p -> assertThat(p.castType()).isNull());
    }

    @Test
    void joinConditionsGiveTheColumnOfTheScannedTable() {
        assertThat(FilterPredicates.joinColumns("(v.pet_id = p.id)", "v"))
                .containsExactly(new Predicate("pet_id", Kind.EQUALITY, 0));
        assertThat(FilterPredicates.joinColumns("((p.id = v.pet_id) AND ((v.code)::text = (p.code)::text))", "v"))
                .containsExactly(new Predicate("pet_id", Kind.EQUALITY, 0),
                        new Predicate("code", Kind.EQUALITY, 0, null, "text"));
        assertThat(FilterPredicates.joinColumns("(\"order\".id = l.\"Order\")", "l"))
                .containsExactly(new Predicate("Order", Kind.EQUALITY, 0));
        for (String other : new String[] {"(a.id = b.id)", "(v.pet_id > p.id)", "(v.id = v.pet_id)", "(v.id = $1)",
                "((v.pet_id = p.id) OR (v.id = p.id))", "(v.pet_id = max(p.id))"}) {
            assertThat(FilterPredicates.joinColumns(other, "v")).as(other).isEmpty();
        }
        assertThat(FilterPredicates.joinColumns(null, "v")).isEmpty();
    }
}
