package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.statistics.Statistics;

/**
 * Properties of the US2.1 rule as {@link NPlusOneDetector} implements it, on generated request traces built from a
 * small pool of normalized PetClinic-like statements (queries with and without placeholders, an IN list, a write).
 * Every property has a fixed seed, so a run is repeatable and a failure reproduces.
 */
class NPlusOneDetectorPropertiesTest {

    private static final String SEED = "20261124";
    /** Unique first statement of every request, so that every other statement has a statement before it. */
    private static final String ROOT = "select * from owners o where o.last_name like ?";
    private static final List<String> POOL = List.of(
            "select * from pets p where p.owner_id = ?",
            "select * from visits v where v.pet_id = ?",
            "select * from types t where t.id in (?, ?)",
            "select count(*) from visits",
            "delete from visits where id = ?",
            "select * from specialties s where s.id = ?");
    private static final List<String> ENDPOINTS = List.of("GET /owners", "GET /owners/{id}", "GET /vets");

    /** One generated request: endpoint and statement indexes into {@link #POOL}, each with a duration. */
    record Request(int endpoint, List<Integer> statements, List<Long> durations) {
    }

    /** Comparable summary of a finding, without the fields that legitimately depend on order (sql text, parent). */
    record Summary(long calls, int repeatMax, double repeatMedian, int affectedRequests, long durationNanos) {
    }

    @Provide
    Arbitrary<List<Request>> traces() {
        Arbitrary<Request> request = Arbitraries.integers().between(0, ENDPOINTS.size() - 1).flatMap(endpoint ->
                Arbitraries.integers().between(0, POOL.size() - 1).list().ofMinSize(0).ofMaxSize(40).flatMap(st ->
                        Arbitraries.longs().between(1, 1_000_000).list().ofSize(st.size())
                                .map(d -> new Request(endpoint, st, d))));
        return request.list().ofMinSize(1).ofMaxSize(8);
    }

    /** Rows of the trace in request order; the first statement of each request is {@link #ROOT}. */
    private static List<StatementRow> rows(List<Request> trace, java.util.function.UnaryOperator<String> render) {
        List<StatementRow> rows = new ArrayList<>();
        long id = 1;
        for (int r = 0; r < trace.size(); r++) {
            Request request = trace.get(r);
            String endpoint = ENDPOINTS.get(request.endpoint());
            String root = render.apply(ROOT);
            rows.add(new StatementRow(id++, "r" + r, endpoint, 7, root, StatementFingerprint.of(root), Rows.CONTROLLER));
            for (int i = 0; i < request.statements().size(); i++) {
                String sql = render.apply(POOL.get(request.statements().get(i)));
                rows.add(new StatementRow(id++, "r" + r, endpoint, request.durations().get(i), sql,
                        StatementFingerprint.of(sql), Rows.CONTROLLER));
            }
        }
        return rows;
    }

    private static Map<List<String>, Summary> summaries(List<NPlusOneFinding> findings) {
        Map<List<String>, Summary> out = new HashMap<>();
        for (NPlusOneFinding f : findings) {
            out.put(List.of(f.endpoint(), f.fingerprint()), new Summary(f.calls(), f.repeatMax(), f.repeatMedian(),
                    f.affectedRequests(), f.durationNanos()));
        }
        assertThat(out).hasSameSizeAs(findings); // one finding per endpoint and fingerprint
        return out;
    }

    @Property(seed = SEED, tries = 300)
    void everyFindingReachesTheThresholdAndIsAParameterisedQuery(@ForAll("traces") List<Request> trace,
                                                                 @ForAll @IntRange(min = 1, max = 12) int threshold) {
        List<NPlusOneFinding> findings = NPlusOneDetector.detect(rows(trace, s -> s), threshold);

        Statistics.collect(findings.isEmpty() ? "none" : "some");
        Statistics.coverage(c -> c.check("some").percentage(p -> p > 20));
        for (NPlusOneFinding f : findings) {
            assertThat(f.repeatMax()).isGreaterThanOrEqualTo(threshold);
            assertThat(f.repeatMedian()).isGreaterThanOrEqualTo(threshold).isLessThanOrEqualTo(f.repeatMax());
            assertThat(f.affectedRequests()).isPositive();
            assertThat(f.calls()).isGreaterThanOrEqualTo((long) threshold * f.affectedRequests())
                    .isLessThanOrEqualTo((long) f.repeatMax() * f.affectedRequests());
            assertThat(f.shareOfEndpointTime()).isBetween(0.0, 1.0);
            assertThat(Fingerprints.isQuery(f.sql())).isTrue();
            assertThat(Fingerprints.placeholders(f.sql())).isPositive();
            assertThat(f.parentFingerprint()).isNotEqualTo(f.fingerprint());
        }
        if (!findings.isEmpty()) {
            // largest share first
            for (int i = 1; i < findings.size(); i++) {
                assertThat(findings.get(i).shareOfEndpointTime())
                        .isLessThanOrEqualTo(findings.get(i - 1).shareOfEndpointTime());
            }
        }
    }

    @Property(seed = SEED, tries = 300)
    void findingsMatchAnIndependentCountOfRepeatsPerRequest(@ForAll("traces") List<Request> trace,
                                                            @ForAll @IntRange(min = 2, max = 12) int threshold) {
        // oracle: per request, count each parameterised query of the pool; the root precedes every repeat
        Map<List<String>, List<Integer>> expected = new HashMap<>();
        for (Request request : trace) {
            Map<Integer, Integer> counts = new HashMap<>();
            request.statements().forEach(s -> counts.merge(s, 1, Integer::sum));
            counts.forEach((statement, count) -> {
                String sql = POOL.get(statement);
                if (count >= threshold && sql.startsWith("select") && sql.contains("?")) {
                    expected.computeIfAbsent(List.of(ENDPOINTS.get(request.endpoint()), StatementFingerprint.of(sql)),
                            k -> new ArrayList<>()).add(count);
                }
            });
        }
        Map<List<String>, Summary> actual = summaries(NPlusOneDetector.detect(rows(trace, s -> s), threshold));

        assertThat(actual.keySet()).isEqualTo(expected.keySet());
        expected.forEach((key, counts) -> {
            Summary s = actual.get(key);
            assertThat(s.calls()).isEqualTo(counts.stream().mapToLong(Integer::longValue).sum());
            assertThat(s.repeatMax()).isEqualTo(Collections.max(counts));
            assertThat(s.affectedRequests()).isEqualTo(counts.size());
        });
    }

    @Property(seed = SEED, tries = 200)
    void raisingTheThresholdNeverAddsFindings(@ForAll("traces") List<Request> trace,
                                              @ForAll @IntRange(min = 1, max = 11) int threshold) {
        List<StatementRow> rows = rows(trace, s -> s);
        Map<List<String>, Summary> low = summaries(NPlusOneDetector.detect(rows, threshold));
        Map<List<String>, Summary> high = summaries(NPlusOneDetector.detect(rows, threshold + 1));

        assertThat(low.keySet()).containsAll(high.keySet());
        high.forEach((key, s) -> {
            assertThat(s.calls()).isLessThanOrEqualTo(low.get(key).calls());
            assertThat(s.repeatMax()).isEqualTo(low.get(key).repeatMax());
        });
    }

    @Property(seed = SEED, tries = 200)
    void whitespaceKeywordCaseAndInListLengthDoNotChangeTheFindings(@ForAll("traces") List<Request> trace,
                                                                   @ForAll long renderSeed) {
        Random random = new Random(renderSeed);
        Map<List<String>, Summary> plain = summaries(NPlusOneDetector.detect(rows(trace, s -> s), 3));
        // each statement is rendered differently: re-spaced, re-cased and with another IN list length
        Map<List<String>, Summary> varied = summaries(NPlusOneDetector.detect(
                rows(trace, s -> render(s, random)), 3));

        assertThat(varied).isEqualTo(plain);
    }

    @Property(seed = SEED, tries = 200)
    void orderOfTheRequestsDoesNotMatter(@ForAll("traces") List<Request> trace, @ForAll long shuffleSeed) {
        List<Request> shuffled = new ArrayList<>(trace);
        Collections.shuffle(shuffled, new Random(shuffleSeed));

        assertThat(summaries(NPlusOneDetector.detect(rows(shuffled, s -> s), 3)))
                .isEqualTo(summaries(NPlusOneDetector.detect(rows(trace, s -> s), 3)));
    }

    @Property(seed = SEED, tries = 200)
    void orderOfTheStatementsAfterTheFirstDoesNotChangeTheRepeatCounts(@ForAll("traces") List<Request> trace,
                                                                       @ForAll long shuffleSeed) {
        // repeats need not be consecutive; with the root first every group keeps a statement before it
        Random random = new Random(shuffleSeed);
        List<Request> shuffled = new ArrayList<>();
        for (Request r : trace) {
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < r.statements().size(); i++) {
                order.add(i);
            }
            Collections.shuffle(order, random);
            List<Integer> statements = new ArrayList<>();
            List<Long> durations = new ArrayList<>();
            order.forEach(i -> {
                statements.add(r.statements().get(i));
                durations.add(r.durations().get(i));
            });
            shuffled.add(new Request(r.endpoint(), statements, durations));
        }

        assertThat(summaries(NPlusOneDetector.detect(rows(shuffled, s -> s), 3)))
                .isEqualTo(summaries(NPlusOneDetector.detect(rows(trace, s -> s), 3)));
    }

    @Property(seed = SEED, tries = 200)
    void statementsOutsideARequestNeverCreateFindings(@ForAll("traces") List<Request> trace,
                                                      @ForAll @IntRange(min = 1, max = 30) int extra) {
        List<StatementRow> rows = new ArrayList<>(rows(trace, s -> s));
        Map<List<String>, Summary> inside = summaries(NPlusOneDetector.detect(rows, 3));
        for (int i = 0; i < extra; i++) {
            String sql = POOL.get(1);
            rows.add(new StatementRow(10_000 + i, null, ENDPOINTS.get(i % ENDPOINTS.size()), 5, sql,
                    StatementFingerprint.of(sql), Rows.CONTROLLER));
        }

        // the extra statements only add endpoint time, so only the share may change
        assertThat(summaries(NPlusOneDetector.detect(rows, 3))).isEqualTo(inside);
    }

    /** Re-spaces, re-cases and re-sizes IN lists; the collector-normalized text keeps its meaning. */
    static String render(String sql, Random random) {
        StringBuilder out = new StringBuilder();
        for (String token : sql.replace("(?, ?)", "(?)").split(" ")) {
            if (out.length() > 0) {
                out.append(List.of(" ", "  ", "\n", "\t ").get(random.nextInt(4)));
            }
            StringBuilder t = new StringBuilder();
            for (char c : token.toCharArray()) {
                t.append(random.nextBoolean() ? Character.toUpperCase(c) : c);
            }
            out.append(t);
        }
        String rendered = out.toString();
        int extra = random.nextInt(5);
        return rendered.replace("(?)", "(?" + ", ?".repeat(extra) + ")");
    }

    @Property(seed = SEED, tries = 50)
    void renderingKeepsTheFingerprint(@ForAll long renderSeed, @ForAll @IntRange(min = 0, max = 5) int statement) {
        String sql = statement == POOL.size() ? ROOT : POOL.get(statement);
        assertThat(StatementFingerprint.of(render(sql, new Random(renderSeed)))).isEqualTo(StatementFingerprint.of(sql));
    }
}
