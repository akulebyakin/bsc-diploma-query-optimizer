package io.github.akulebyakin.qopt.replay.params;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.replay.params.ParameterBinding.Column;
import io.github.akulebyakin.qopt.replay.params.ParameterBinding.Operator;
import io.github.akulebyakin.qopt.replay.params.ParameterBinding.Pagination;
import io.github.akulebyakin.qopt.replay.params.ParameterBinding.Unresolved;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Edge cases of {@link ColumnInference}: statement boundaries (a placeholder or name as the first or last token),
 * the less common predicate forms, alias resolution and the exact reasons given for a refusal. Malformed statements
 * must give {@link Unresolved}, never an exception.
 */
class ColumnInferenceEdgeCasesTest {

    private static final ColumnRef OWNERS_ID = new ColumnRef(null, "owners", "id");

    private static List<ParameterBinding> bindings(String sql) {
        return ColumnInference.infer(sql).bindings();
    }

    private static String reason(String sql) {
        ParameterBinding b = bindings(sql).get(0);
        assertThat(b).isInstanceOf(Unresolved.class);
        return ((Unresolved) b).reason();
    }

    @Test
    void reasonQuotesTheTokensAroundThePlaceholder() {
        // the snippet runs from 8 tokens before the placeholder to 1 token after it
        assertThat(reason("select * from owners o where lower(o.last_name) = ? and o.id = 1"))
                .isEqualTo("operand is not a plain column near 'where lower(o.last_name) = ? and'");
        // at the start and the end of the statement the snippet is cut at the first and last token
        assertThat(reason("? = 1")).isEqualTo("placeholder at statement start near '? ='");
        assertThat(reason("select * from owners where id = coalesce(1, ?)"))
                .isEqualTo("placeholder in a list or function call that is not 'col IN (?, ...)' near "
                        + "'owners where id = coalesce(1, ?)'");
    }

    @ParameterizedTest
    @ValueSource(strings = {"* 2", "- 1", "/ 2", "% 2", "^ 2", "::int", "|| 'x'", "+ 1"})
    void placeholderFollowedByAnOperatorIsAnExpression(String tail) {
        assertThat(reason("select * from owners o where o.id = ? " + tail))
                .startsWith("placeholder is part of an expression");
    }

    @ParameterizedTest
    @ValueSource(strings = {"o.id(", "o.id::text", "o.id || 'x'", "o.id + 1", "o.id - 1", "o.id * 2", "o.id / 2",
            "o.id % 2", "o."})
    void reversedComparisonNeedsAPlainColumnOnTheRight(String right) {
        assertThat(reason("select * from owners o where ? = " + right)).startsWith("column is part of an expression");
    }

    @Test
    void reversedComparisonAfterEveryPredicateStart() {
        for (String start : new String[] {"where", "and", "or", "on", "not", "having", "when", "WHERE ("}) {
            assertThat(bindings("select * from owners o " + start + " ? <= o.id"))
                    .as(start).containsExactly(new Column(1, OWNERS_ID, Operator.COMPARISON, 0));
        }
        // after anything else a leading placeholder is not a predicate operand
        assertThat(reason("select * from owners o where o.id = 1 + ? = o.id"))
                .startsWith("unsupported placeholder context");
    }

    @Test
    void reversedComparisonAtTheEndOfTheStatementIsRefused() {
        assertThat(reason("select * from owners where ? =")).startsWith("operand is not a plain column");
        assertThat(bindings("select * from owners where ? = id"))
                .containsExactly(new Column(1, OWNERS_ID, Operator.EQUALS, 0));
    }

    @Test
    void fetchNextIsPaginationButFirstWithoutFetchIsNot() {
        assertThat(bindings("select * from owners fetch next ? rows only")).containsExactly(
                new Pagination(1, "FETCH FIRST"));
        assertThat(reason("select * from owners order by first ?")).startsWith("unsupported placeholder context");
        assertThat(reason("first ?")).startsWith("unsupported placeholder context");
        // a pagination keyword as the first token is still found
        assertThat(bindings("limit ?")).containsExactly(new Pagination(1, "LIMIT"));
    }

    @Test
    void inListAtTheEdgesOfTheStatement() {
        // unterminated list at the end, and a list with no IN before it at the start
        assertThat(bindings("select * from owners where id in (?")).singleElement()
                .isInstanceOf(Unresolved.class);
        assertThat(bindings("?, ?")).hasSize(2).allSatisfy(b -> assertThat(b).isInstanceOf(Unresolved.class));
        assertThat(bindings("select * from owners where id not in (?, ?)")).containsExactly(
                new Column(1, OWNERS_ID, Operator.IN, 0), new Column(2, OWNERS_ID, Operator.IN, 1));
        assertThat(reason("select * from owners where id in ((?), ?)"))
                .startsWith("placeholder in a list or function call");
    }

    @Test
    void namesAtTheEdgesOfTheStatementAreRefusedNotThrown() {
        assertThat(reason("like ?")).startsWith("operand is not a plain column");
        assertThat(reason("between ? and ?")).startsWith("operand is not a plain column");
        assertThat(reason(".id = ?")).startsWith("column is part of an expression");
        assertThat(reason("= ?")).startsWith("operand is not a plain column");
    }

    @Test
    void betweenUpperBoundNeedsAResolvedLowerBound() {
        assertThat(bindings("select * from owners o where lower(o.id) between ? and ?")).extracting(b ->
                ((Unresolved) b).reason()).satisfiesExactly(
                r -> assertThat(r).startsWith("operand is not a plain column"),
                r -> assertThat(r).isEqualTo("lower BETWEEN bound unresolved near '(o.id) between ? and ?'"));
        // "? and ?" outside BETWEEN is not a range
        assertThat(bindings("select * from owners o where o.id = ? and ? = o.id")).containsExactly(
                new Column(1, OWNERS_ID, Operator.EQUALS, 0), new Column(2, OWNERS_ID, Operator.EQUALS, 0));
    }

    @Test
    void escapeRestorationNeedsAPlaceholderRightAfterEscape() {
        // a constant pattern with a masked escape: the escape is restored, the pattern is not a parameter
        InferredStatement constant = ColumnInference.infer("select * from owners o where o.name like 'a%' escape ?");
        assertThat(constant.executableSql()).isEqualTo("select * from owners o where o.name like 'a%' escape '\\'");
        assertThat(constant.bindings()).isEmpty();
        // two masked escapes are both restored and counted
        InferredStatement two = ColumnInference.infer(
                "select * from owners o where o.a like ? escape ? and o.b like ? escape ?");
        assertThat(two.executableSql()).isEqualTo(
                "select * from owners o where o.a like ? escape '\\' and o.b like ? escape '\\'");
        assertThat(two.notes()).singleElement().asString().contains("(2x)");
        assertThat(two.bindings()).extracting(ParameterBinding::index).containsExactly(1, 2);
        // ESCAPE as the last token (no placeholder after it) changes nothing
        InferredStatement trailing = ColumnInference.infer("select * from owners o where o.a like ? escape");
        assertThat(trailing.executableSql()).isEqualTo("select * from owners o where o.a like ? escape");
        assertThat(trailing.notes()).isEmpty();
        assertThat(trailing.bindings()).hasSize(1);
    }

    @Test
    void qualifiersResolveByAliasByTableNameAndByFullName() {
        assertThat(bindings("select * from owners where owners.id = ?"))
                .containsExactly(new Column(1, OWNERS_ID, Operator.EQUALS, 0));
        assertThat(bindings("select * from owners o where public.owners.id = ?"))
                .containsExactly(new Column(1, new ColumnRef("public", "owners", "id"), Operator.EQUALS, 0));
        assertThat(reason("select * from owners o where a.public.owners.id = ?"))
                .startsWith("column name with more than three parts");
        // a self-join registers the table name twice for the same table: still resolvable
        assertThat(bindings("select * from owners o join owners p on p.id = o.id where owners.id = ?"))
                .containsExactly(new Column(1, OWNERS_ID, Operator.EQUALS, 0));
        // an alias equal to another table's name is ambiguous
        assertThat(reason("select * from owners join pets owners on owners.id = 1 where owners.id = ?"))
                .startsWith("alias 'owners' names a derived table or two different tables");
    }

    @Test
    void commaSeparatedTablesWithAndWithoutAliases() {
        assertThat(bindings("select * from owners, pets p where p.id = ?"))
                .containsExactly(new Column(1, new ColumnRef(null, "pets", "id"), Operator.EQUALS, 0));
        assertThat(bindings("select * from owners as o, pets as p where o.id = ?"))
                .containsExactly(new Column(1, OWNERS_ID, Operator.EQUALS, 0));
        assertThat(ColumnInference.tables("select * from owners, pets, visits v")).containsExactlyInAnyOrder(
                "owners", "pets", "visits");
        // a comma after a JOIN table is not a table list
        assertThat(ColumnInference.tables("select a, b from owners o join pets p on p.id = o.id, visits"))
                .containsExactlyInAnyOrder("owners", "pets");
    }

    @Test
    void derivedTablesAndFunctionsAreUnresolvable() {
        assertThat(reason("select * from (select a from (select 1 a) x) d where d.a = ?"))
                .startsWith("alias 'd' names a derived table or two different tables");
        assertThat(reason("select * from generate_series(1, 3) g where g.x = ?"))
                .startsWith("alias 'g' names a derived table or two different tables");
        assertThat(reason("select * from lateral (select 1) l where l.x = ?"))
                .startsWith("alias 'l' names a derived table or two different tables");
        assertThat(reason("select * from owners, (select 1) d where id = ?"))
                .startsWith("unqualified column 'id' with several or derived tables");
        assertThat(reason("select * from owners o where q.id = ?")).startsWith("unknown table or alias 'q'");
        // a derived table without an alias, and a function call that is never closed
        assertThat(ColumnInference.tables("select * from (select 1 from pets)")).containsExactly("pets");
        assertThat(ColumnInference.tables("select * from generate_series(1, 3")).isEmpty();
    }

    @Test
    void tableNamesAtTheEndOfTheStatement() {
        assertThat(ColumnInference.tables("select * from owners")).containsExactly("owners");
        assertThat(ColumnInference.tables("select * from public.owners")).containsExactly("owners");
        assertThat(ColumnInference.tables("select * from public.")).containsExactly("public");
        assertThat(ColumnInference.tables("select * from owners as")).containsExactly("owners");
        assertThat(ColumnInference.tables("select * from lateral")).isEmpty();
        assertThat(ColumnInference.tables("select * from")).isEmpty();
        assertThat(ColumnInference.tables("select * from where")).isEmpty();
    }

    @Test
    void toStringOfBindingsIsReadable() {
        assertThat(new Column(2, OWNERS_ID, Operator.IN, 0)).hasToString("$2: owners.id IN");
        assertThat(new Column(3, OWNERS_ID, Operator.IN, 1)).hasToString("$3: owners.id IN #1");
        assertThat(new Column(1, new ColumnRef("public", "owners", "id"), Operator.EQUALS, 0))
                .hasToString("$1: public.owners.id EQUALS");
        assertThat(new Pagination(4, "LIMIT")).hasToString("$4: LIMIT");
        assertThat(new Unresolved(5, "why")).hasToString("$5: unresolved (why)");
    }

    @Test
    void columnRefQuotesEveryPart() {
        assertThat(new ColumnRef(null, "Owners", "last\"name").quotedTable()).isEqualTo("\"Owners\"");
        assertThat(new ColumnRef("my schema", "owners", "id").quotedTable()).isEqualTo("\"my schema\".\"owners\"");
        assertThat(new ColumnRef(null, "owners", "last\"name").quotedColumn()).isEqualTo("\"last\"\"name\"");
    }

    @Test
    void comparisonWithAConstantOrAFirstWithoutFetchIsRefused() {
        assertThat(reason("select * from owners where ? = 5")).startsWith("operand is not a plain column");
        assertThat(reason("first ? rows only")).startsWith("unsupported placeholder context");
        // an unterminated derived table hides everything after it
        assertThat(ColumnInference.tables("a, b from (x")).isEmpty();
    }
}
