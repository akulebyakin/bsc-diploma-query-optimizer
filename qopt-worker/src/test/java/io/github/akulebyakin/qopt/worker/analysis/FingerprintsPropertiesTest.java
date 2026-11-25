package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.worker.analysis.FilterPredicates.Predicate;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

/**
 * Properties of the fingerprint and of the SQL rewriting used for planning ({@link Fingerprints}), and of the filter
 * reader ({@link FilterPredicates}), on generated normalized statements. The input of {@link Fingerprints} is the
 * collector's normalized SQL, in which literals are already {@code ?}; masking literals is the collector's job and is
 * not a property of this class. Every property has a fixed seed.
 */
class FingerprintsPropertiesTest {

    private static final String SEED = "20261124";
    private static final Pattern POSITIONAL = Pattern.compile("\\$(\\d+)");

    /** A normalized statement built from words, comparisons with placeholders and IN lists. */
    @Provide
    Arbitrary<String> statements() {
        Arbitrary<String> column = Arbitraries.of("id", "o.city", "p.owner_id", "\"Last Name\"", "v.visit_date");
        Arbitrary<String> op = Arbitraries.of("=", "<", ">=", "<>", "like");
        Arbitrary<String> comparison = Combinators.combine(column, op).as((c, o) -> c + " " + o + " ?");
        Arbitrary<String> inList = Combinators.combine(column, Arbitraries.integers().between(1, 6))
                .as((c, n) -> c + " in (" + String.join(", ", java.util.Collections.nCopies(n, "?")) + ")");
        Arbitrary<String> constant = Combinators.combine(column, Arbitraries.of("'a?b'", "1", "\"q?\""))
                .as((c, v) -> c + " = " + v);
        Arbitrary<String> predicate = Arbitraries.oneOf(comparison, inList, constant);
        return Combinators.combine(Arbitraries.of("owners o", "pets p", "visits v", "\"Order\" x"),
                        predicate.list().ofMinSize(1).ofMaxSize(5),
                        Arbitraries.of("", " order by 1", " limit ?", " -- trailing ?"))
                .as((table, preds, tail) -> "select * from " + table + " where " + String.join(" and ", preds) + tail);
    }

    @Property(seed = SEED, tries = 300)
    void normalizationIsIdempotent(@ForAll("statements") String sql) {
        String once = StatementFingerprint.normalize(sql);
        assertThat(StatementFingerprint.normalize(once)).isEqualTo(once);
        assertThat(StatementFingerprint.of(once)).isEqualTo(StatementFingerprint.of(sql)).hasSize(64);
    }

    @Property(seed = SEED, tries = 300)
    void whitespaceAndCaseOutsideQuotesDoNotChangeTheFingerprint(@ForAll("statements") String sql,
                                                                 @ForAll long seed) {
        Random random = new Random(seed);
        StringBuilder varied = new StringBuilder(random.nextBoolean() ? "  " : "\n");
        boolean quoted = false;
        for (char c : sql.toCharArray()) {
            if (c == '"') {
                quoted = !quoted;
            }
            if (!quoted && c == ' ') {
                varied.append(List.of(" ", "   ", "\n", "\t", " \r\n ").get(random.nextInt(5)));
            } else if (!quoted && random.nextBoolean()) {
                varied.append(Character.toUpperCase(c));
            } else {
                varied.append(c);
            }
        }
        varied.append(random.nextBoolean() ? " " : "\t\n");
        assertThat(StatementFingerprint.of(varied.toString())).isEqualTo(StatementFingerprint.of(sql));
        // the case of a double-quoted identifier is significant
        if (sql.contains("\"Last Name\"")) {
            assertThat(StatementFingerprint.of(sql.replace("\"Last Name\"", "\"last name\"")))
                    .isNotEqualTo(StatementFingerprint.of(sql));
        }
    }

    @Property(seed = SEED, tries = 200)
    void inListLengthDoesNotChangeTheFingerprintButTheOperatorDoes(@ForAll @IntRange(min = 1, max = 50) int a,
                                                                  @ForAll @IntRange(min = 1, max = 50) int b) {
        String list = "select * from visits v where v.pet_id in (%s) and v.id > ?";
        String first = list.formatted(String.join(", ", java.util.Collections.nCopies(a, "?")));
        String second = list.formatted(String.join(",", java.util.Collections.nCopies(b, "?")));
        assertThat(StatementFingerprint.of(first)).isEqualTo(StatementFingerprint.of(second));
        assertThat(StatementFingerprint.of(first)).isNotEqualTo(StatementFingerprint.of("select * from visits v where v.pet_id = ?"
                + " and v.id > ?"));
    }

    @Property(seed = SEED, tries = 300)
    void positionalParametersAreNumberedOneToNInOrder(@ForAll("statements") String sql) {
        int n = Fingerprints.placeholders(sql);
        Matcher m = POSITIONAL.matcher(Fingerprints.toPositional(sql));
        List<Integer> numbers = new ArrayList<>();
        while (m.find()) {
            numbers.add(Integer.parseInt(m.group(1)));
        }
        List<Integer> expected = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            expected.add(i);
        }
        assertThat(numbers).isEqualTo(expected);
        // no placeholder is left outside quotes and comments: rewriting again changes nothing
        assertThat(Fingerprints.placeholders(Fingerprints.toPositional(sql))).isZero();
    }

    @Property(seed = SEED, tries = 300)
    void literalsReplaceTheirPlaceholdersAndTheRestIsRenumberedWithoutGaps(@ForAll("statements") String sql,
                                                                         @ForAll long seed) {
        int n = Fingerprints.placeholders(sql);
        Random random = new Random(seed);
        Map<Integer, String> literals = new LinkedHashMap<>();
        for (int k = 1; k <= n; k++) {
            if (random.nextInt(3) == 0) {
                literals.put(k, Fingerprints.PREFIX_LITERAL);
            }
        }
        String planning = Fingerprints.toPlanningSql(sql, literals);
        Matcher m = POSITIONAL.matcher(planning);
        int count = 0;
        while (m.find()) {
            assertThat(Integer.parseInt(m.group(1))).isEqualTo(++count);
        }
        assertThat(count).isEqualTo(n - literals.size());
    }

    @Property(seed = SEED, tries = 300)
    void filterConjunctionsAreReadBackInOrder(@ForAll("terms") List<Predicate> terms, @ForAll boolean qualify,
                                              @ForAll boolean extraParens) {
        List<String> printed = new ArrayList<>();
        for (Predicate p : terms) {
            String op = switch (p.kind()) {
                case EQUALITY -> "=";
                case LIKE -> "~~";
                case RANGE -> p.paramIndex() % 2 == 0 ? ">=" : "<";
            };
            printed.add("(" + (qualify ? "t." : "") + p.column() + " " + op + " $" + p.paramIndex() + ")");
        }
        String filter = String.join(" AND ", printed);
        if (terms.size() > 1 || extraParens) {
            filter = "(" + filter + ")";
        }
        assertThat(FilterPredicates.parse(filter, "t")).isEqualTo(terms);
        // the same terms under another alias are not this scan's columns, and any OR makes the filter unreadable
        if (qualify) {
            assertThat(FilterPredicates.parse(filter, "u")).isEmpty();
        }
        assertThat(FilterPredicates.parse("(" + filter + " OR (x = $99))", "t")).isEmpty();
    }

    @Provide
    Arbitrary<List<Predicate>> terms() {
        Arbitrary<Predicate> term = Combinators.combine(Arbitraries.of("id", "city", "last_name", "visit_date"),
                        Arbitraries.of(Kind.values()), Arbitraries.integers().between(1, 20))
                .as(Predicate::new);
        return term.list().ofMinSize(1).ofMaxSize(6);
    }
}
