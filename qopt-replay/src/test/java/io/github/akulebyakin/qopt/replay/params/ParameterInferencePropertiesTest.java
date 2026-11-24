package io.github.akulebyakin.qopt.replay.params;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.BatchForm;

import java.util.ArrayList;
import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

/**
 * Properties of the pure parameter-synthesis steps of ADR 0005: lexing, column inference, LIKE patterns and the SQL of
 * the N+1 batch variant. Every property has a fixed seed.
 */
class ParameterInferencePropertiesTest {

    private static final String SEED = "20261124";

    /** Arbitrary text from SQL-ish characters, including quotes, comments, operators and non-ASCII letters. */
    @Provide
    Arbitrary<String> sqlText() {
        return Arbitraries.strings().withChars("abcxyz_019 .,()?'\"-*/=<>!:|$\n\té").ofMaxLength(80);
    }

    @Property(seed = SEED, tries = 1000)
    void tokensAreOrderedDisjointAndTheirTextIsTheSource(@ForAll("sqlText") String sql) {
        List<SqlToken> tokens = SqlLexer.tokenize(sql);
        int previousEnd = 0;
        for (SqlToken t : tokens) {
            assertThat(t.start()).isGreaterThanOrEqualTo(previousEnd);
            assertThat(t.end()).isGreaterThan(t.start()).isLessThanOrEqualTo(sql.length());
            assertThat(sql.substring(t.start(), t.end())).isEqualTo(t.text());
            previousEnd = t.end();
        }
    }

    @Property(seed = SEED, tries = 1000)
    void inferenceNeverThrowsAndNumbersEveryPlaceholder(@ForAll("sqlText") String sql) {
        InferredStatement s = ColumnInference.infer(sql);
        long placeholders = SqlLexer.tokenize(sql).stream().filter(t -> t.kind() == SqlToken.Kind.PLACEHOLDER).count();
        int restoredEscapes = s.notes().isEmpty() ? 0 : Integer.parseInt(
                s.notes().get(0).replaceAll(".*\\((\\d+)x\\).*", "$1"));

        assertThat(s.bindings()).hasSize((int) placeholders - restoredEscapes);
        for (int i = 0; i < s.bindings().size(); i++) {
            assertThat(s.bindings().get(i).index()).isEqualTo(i + 1);
        }
        // the executable text differs only by restored escape literals
        assertThat(s.executableSql().replace("'\\'", "?")).isEqualTo(sql);
    }

    @Provide
    Arbitrary<String> predicates() {
        Arbitrary<String> column = Arbitraries.of("o.id", "o.city", "p.owner_id", "p.name");
        Arbitrary<String> single = Combinators.combine(column, Arbitraries.of("=", "<", ">=", "<>", "!=", "like",
                "not like", "ilike")).as((c, op) -> c + " " + op + " ?");
        Arbitrary<String> reversed = column.map(c -> "? = " + c);
        Arbitrary<String> between = column.map(c -> c + " between ? and ?");
        Arbitrary<String> in = Combinators.combine(column, Arbitraries.integers().between(1, 5))
                .as((c, n) -> c + " in (" + String.join(", ", java.util.Collections.nCopies(n, "?")) + ")");
        return Arbitraries.oneOf(single, reversed, between, in).list().ofMinSize(1).ofMaxSize(5)
                .map(list -> String.join(" and ", list));
    }

    @Property(seed = SEED, tries = 500)
    void supportedPredicatesOnKnownAliasesAreAlwaysResolved(@ForAll("predicates") String where) {
        String sql = "select * from owners o join pets p on p.owner_id = o.id where " + where;
        InferredStatement s = ColumnInference.infer(sql);

        assertThat(s.bindings()).isNotEmpty().allSatisfy(b -> {
            assertThat(b).isInstanceOf(ParameterBinding.Column.class);
            ColumnRef col = ((ParameterBinding.Column) b).column();
            assertThat(col.table()).isIn("owners", "pets");
        });
    }

    @Property(seed = SEED, tries = 500)
    void escapedTextMatchesOnlyItselfAsALikePattern(@ForAll("anyText") String text) {
        String pattern = LikePatterns.escape(text);
        // unescaping (backslash takes the next character literally) gives the text back
        assertThat(unescape(pattern)).isEqualTo(text);
        // no unescaped wildcard is left
        assertThat(pattern.replaceAll("\\\\.", "")).doesNotContain("%", "_");
    }

    @Property(seed = SEED, tries = 500)
    void prefixPatternIsAnEscapedPrefixOfTheValueFollowedByOneWildcard(@ForAll("anyText") String value,
                                                                      @ForAll @IntRange(min = 0, max = 300) int n) {
        String pattern = LikePatterns.prefixPattern(value, n);
        assertThat(pattern).endsWith("%");
        String prefix = unescape(pattern.substring(0, pattern.length() - 1));
        assertThat(value).startsWith(prefix);
        assertThat(prefix.codePointCount(0, prefix.length()))
                .isEqualTo(Math.min(n, value.codePointCount(0, value.length())));
    }

    @Property(seed = SEED, tries = 500)
    void prefixLengthIsClampedIntoTheBucket(@ForAll @IntRange(min = 0, max = 1000) int preferred,
                                            @ForAll LengthBucket bucket) {
        int length = LikePatterns.prefixLength(preferred, bucket);
        // the pattern is prefix + '%', so its total length is length + 1
        switch (bucket) {
            case NOT_APPLICABLE -> assertThat(length).isEqualTo(preferred);
            case EMPTY -> assertThat(length).isZero();
            case UP_TO_8 -> assertThat(length + 1).isBetween(1, 8);
            case UP_TO_32 -> assertThat(length + 1).isBetween(9, 32);
            case UP_TO_255 -> assertThat(length + 1).isBetween(33, 255);
            case LONGER -> assertThat(length + 1).isGreaterThan(255);
        }
        if (bucket != LengthBucket.EMPTY && bucket != LengthBucket.NOT_APPLICABLE) {
            // inside the bucket the preferred length is kept
            int lo = switch (bucket) {
                case UP_TO_8 -> 0;
                case UP_TO_32 -> 8;
                case UP_TO_255 -> 32;
                default -> 255;
            };
            int hi = switch (bucket) {
                case UP_TO_8 -> 7;
                case UP_TO_32 -> 31;
                case UP_TO_255 -> 254;
                default -> Integer.MAX_VALUE;
            };
            if (preferred >= lo && preferred <= hi) {
                assertThat(length).isEqualTo(preferred);
            }
        }
    }

    @Provide
    Arbitrary<String> anyText() {
        // single characters and one supplementary code point (two UTF-16 units), so that prefixes count code points
        return Arbitraries.of("a", "b", "%", "_", "\\", " ", "é", "😀").list().ofMaxSize(20)
                .map(parts -> String.join("", parts));
    }

    @Property(seed = SEED, tries = 300)
    void batchTemplateExpandsToOnePlaceholderPerId(@ForAll @IntRange(min = 1, max = 500) int ids,
                                                   @ForAll("childStatements") String child) {
        String template = NPlusOneWorkload.batchTemplateOf(child, BatchForm.IN_LIST);
        NPlusOneWorkload.validateTemplate(template, BatchForm.IN_LIST);
        NPlusOneWorkload.validateTemplate(NPlusOneWorkload.batchTemplateOf(child, BatchForm.ANY_ARRAY),
                BatchForm.ANY_ARRAY);
        String expanded = NPlusOneWorkload.expandInList(template, ids);

        assertThat(expanded.chars().filter(c -> c == '?').count()).isEqualTo(ids);
        // only the list changed: the text before and after it is the child statement's
        int eq = child.indexOf('?');
        String head = child.substring(0, eq).replaceAll("\\s*=\\s*$", "");
        assertThat(expanded).startsWith(head + " in (").endsWith(")" + child.substring(eq + 1));
    }

    @Provide
    Arbitrary<String> childStatements() {
        return Combinators.combine(Arbitraries.of("v.pet_id", "pet_id", "\"Pet\".id"), Arbitraries.of("=", " = ", "= "),
                        Arbitraries.of("", " order by v.visit_date", " order by 1 desc"))
                .as((col, eq, tail) -> "select v.id from visits v where " + col + eq + "?" + tail);
    }

    private static String unescape(String pattern) {
        StringBuilder out = new StringBuilder();
        List<Character> chars = new ArrayList<>();
        for (char c : pattern.toCharArray()) {
            chars.add(c);
        }
        for (int i = 0; i < chars.size(); i++) {
            char c = chars.get(i);
            if (c == '\\' && i + 1 < chars.size()) {
                out.append(chars.get(++i));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
