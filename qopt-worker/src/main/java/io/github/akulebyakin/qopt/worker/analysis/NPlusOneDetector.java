package io.github.akulebyakin.qopt.worker.analysis;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * US2.1 rule: within one request, a statement followed by at least {@code threshold} statements of one fingerprint
 * that differ only in parameter values (the fingerprint has at least one placeholder) is an N+1 occurrence. The
 * repeated statements need not be consecutive (PetClinic interleaves {@code pets} and {@code visits}). The parent is
 * the nearest statement with a different fingerprint before the first repeat. Statements outside a request are ignored.
 * Only queries (SELECT or WITH) count: repeated writes (e.g. a DELETE per row) are a batching problem with a different
 * fix, not an N+1 load. Without bind values, repeats with identical values cannot be told apart and are counted too.
 *
 * <p>Requests are fed one at a time ({@link #acceptRequest}); occurrences are aggregated per endpoint and repeated
 * fingerprint into findings.
 */
public final class NPlusOneDetector {

    private final int threshold;
    /** Services with Open Session in View on, by application name. */
    private final Set<String> openInView;
    private final Map<Key, Accumulator> accumulators = new LinkedHashMap<>();

    public NPlusOneDetector(int threshold) {
        this(threshold, Set.of());
    }

    /** @param openInView services with Open Session in View on, by application name */
    public NPlusOneDetector(int threshold, Set<String> openInView) {
        if (threshold < 1) {
            throw new IllegalArgumentException("threshold must be at least 1");
        }
        this.threshold = threshold;
        this.openInView = openInView;
    }

    /** Convenience for tests and small inputs: groups rows by request (input order kept) and detects. */
    public static List<NPlusOneFinding> detect(List<StatementRow> rows, int threshold) {
        NPlusOneDetector detector = new NPlusOneDetector(threshold);
        Map<String, List<StatementRow>> requests = new LinkedHashMap<>();
        Map<String, Long> endpointTotals = new HashMap<>();
        for (StatementRow row : rows) {
            endpointTotals.merge(row.endpoint(), row.durationNanos(), Long::sum);
            if (row.requestId() != null) {
                requests.computeIfAbsent(row.requestId(), k -> new ArrayList<>()).add(row);
            }
        }
        requests.values().forEach(detector::acceptRequest);
        return detector.findings(endpointTotals);
    }

    /** All statements of one request in execution order. */
    public void acceptRequest(List<StatementRow> request) {
        if (request.isEmpty() || request.get(0).requestId() == null) {
            return;
        }
        Map<String, List<Integer>> positions = new LinkedHashMap<>();
        for (int i = 0; i < request.size(); i++) {
            positions.computeIfAbsent(request.get(i).fingerprint(), k -> new ArrayList<>()).add(i);
        }
        for (Map.Entry<String, List<Integer>> entry : positions.entrySet()) {
            List<Integer> repeats = entry.getValue();
            StatementRow first = request.get(repeats.get(0));
            if (repeats.size() < threshold || !Fingerprints.isQuery(first.sql())
                    || Fingerprints.placeholders(first.sql()) == 0) {
                continue;
            }
            StatementRow parent = null;
            boolean returnsRows = false;
            Map<String, StatementRow> nearestByTable = new LinkedHashMap<>();
            Set<String> seen = new HashSet<>(Set.of(entry.getKey()));
            for (int i = repeats.get(0) - 1; i >= 0; i--) {
                StatementRow before = request.get(i);
                if (!seen.add(before.fingerprint())) {
                    continue;
                }
                boolean rows = Fingerprints.isQuery(before.sql()) && !NPlusOneAdvisor.isAggregate(before.sql());
                // the nearest statement that returns rows; without one, the nearest statement
                if (parent == null || (rows && !returnsRows)) {
                    parent = before;
                    returnsRows = rows;
                }
                if (rows) {
                    NPlusOneAdvisor.firstTableName(before.sql())
                            .ifPresent(t -> nearestByTable.putIfAbsent(t.toLowerCase(Locale.ROOT), before));
                }
            }
            if (parent == null) {
                continue; // no statement before the repeats, so nothing is "followed by" them
            }
            Accumulator acc = accumulators.computeIfAbsent(new Key(first.endpoint(), entry.getKey()),
                    k -> new Accumulator(first.sql()));
            acc.repeatCounts.add(repeats.size());
            if (!sharesSession(first) && StatementRow.inSeparateTransactions(repeats.stream().map(request::get).toList(), threshold)) {
                acc.ownTransactions++;
            }
            acc.parents.merge(parent.fingerprint(), 1, Integer::sum);
            acc.parentSql.putIfAbsent(parent.fingerprint(), parent.sql());
            nearestByTable.forEach((table, row) -> {
                acc.parentsByTable.computeIfAbsent(table, k -> new LinkedHashMap<>())
                        .merge(row.fingerprint(), 1, Integer::sum);
                acc.parentSql.putIfAbsent(row.fingerprint(), row.sql());
            });
            for (int position : repeats) {
                StatementRow child = request.get(position);
                acc.durationNanos += child.durationNanos();
                if (child.location() != null && child.location().known()) {
                    acc.locations.merge(child.location(), 1, Integer::sum);
                }
            }
        }
    }

    /** With Open Session in View one session lives through all transactions of a web request, so it can batch (DEF-83). */
    private boolean sharesSession(StatementRow row) {
        return row.service() != null && openInView.contains(row.service())
                && EndpointKind.of(row.endpoint()) == EndpointKind.HTTP;
    }

    /** Findings ordered by share of endpoint time, largest first; {@code endpointTotals} may contain a null key. */
    public List<NPlusOneFinding> findings(Map<String, Long> endpointTotals) {
        List<NPlusOneFinding> findings = new ArrayList<>();
        for (Map.Entry<Key, Accumulator> entry : accumulators.entrySet()) {
            Key key = entry.getKey();
            Accumulator acc = entry.getValue();
            String parentFingerprint = mostFrequent(acc.parents);
            Map<String, NPlusOneFinding.Parent> parentsByTable = new HashMap<>();
            acc.parentsByTable.forEach((table, counts) -> {
                String fingerprint = mostFrequent(counts);
                parentsByTable.put(table, new NPlusOneFinding.Parent(fingerprint, acc.parentSql.get(fingerprint)));
            });
            long total = endpointTotals.getOrDefault(key.endpoint(), 0L);
            findings.add(new NPlusOneFinding(
                    key.endpoint(),
                    key.fingerprint(),
                    acc.sql,
                    parentFingerprint,
                    acc.parentSql.get(parentFingerprint),
                    acc.repeatCounts.stream().mapToLong(Integer::longValue).sum(),
                    Collections.max(acc.repeatCounts),
                    median(acc.repeatCounts),
                    acc.repeatCounts.size(),
                    acc.durationNanos,
                    total == 0 ? 0.0 : (double) acc.durationNanos / total,
                    acc.locations.isEmpty() ? StatementRow.Location.UNKNOWN : mostFrequent(acc.locations),
                    parentsByTable,
                    2 * acc.ownTransactions > acc.repeatCounts.size()));
        }
        findings.sort(Comparator.comparingDouble(NPlusOneFinding::shareOfEndpointTime).reversed());
        return findings;
    }

    static double median(List<Integer> values) {
        List<Integer> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2).doubleValue() : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
    }

    /** Most frequent key; ties go to the key seen first. */
    private static <T> T mostFrequent(Map<T, Integer> counts) {
        T best = null;
        int bestCount = -1;
        for (Map.Entry<T, Integer> e : counts.entrySet()) {
            if (e.getValue() > bestCount) {
                best = e.getKey();
                bestCount = e.getValue();
            }
        }
        return best;
    }

    private record Key(String endpoint, String fingerprint) {
        Key {
            Objects.requireNonNull(fingerprint);
        }
    }

    private static final class Accumulator {
        final String sql;
        final List<Integer> repeatCounts = new ArrayList<>();
        final Map<String, Integer> parents = new LinkedHashMap<>();
        final Map<String, Map<String, Integer>> parentsByTable = new LinkedHashMap<>();
        final Map<String, String> parentSql = new HashMap<>();
        final Map<StatementRow.Location, Integer> locations = new LinkedHashMap<>();
        long durationNanos;
        int ownTransactions;

        Accumulator(String sql) {
            this.sql = sql;
        }
    }
}
