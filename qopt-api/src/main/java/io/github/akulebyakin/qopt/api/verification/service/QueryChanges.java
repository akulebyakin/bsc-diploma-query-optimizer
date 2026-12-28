package io.github.akulebyakin.qopt.api.verification.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The queries of one replayed request from the stored evidence (ADR 0108; keys {@code beforeQueries} and
 * {@code afterQueries}: lists of {@code label}, {@code sql}, {@code statements} and {@code nanos} of one execution of
 * the workload). The times are shares of the median request, so that they add up to the time the verdict compares.
 */
final class QueryChanges {

    private record Key(String label, String sql) {
    }

    private QueryChanges() {
    }

    /** The queries in the order they ran, those of the before variant first; empty for results without them. */
    static List<QueryChange> of(Map<String, Object> evidence, double beforeMedianMs, double afterMedianMs) {
        if (evidence == null) {
            return List.of();
        }
        int requests = parameterSets(evidence);
        Map<Key, QueryChange.Load> before = loads(evidence.get("beforeQueries"), requests, beforeMedianMs);
        Map<Key, QueryChange.Load> after = loads(evidence.get("afterQueries"), requests, afterMedianMs);
        if (before.isEmpty() || after.isEmpty()) {
            return List.of();
        }
        Set<Key> keys = new LinkedHashSet<>(before.keySet());
        keys.addAll(after.keySet());
        List<QueryChange> changes = new ArrayList<>();
        for (Key key : keys) {
            changes.add(new QueryChange(key.label(), key.sql(), before.get(key), after.get(key)));
        }
        return List.copyOf(changes);
    }

    private static Map<Key, QueryChange.Load> loads(Object stored, int requests, double medianMs) {
        Map<Key, QueryChange.Load> loads = new LinkedHashMap<>();
        if (!(stored instanceof List<?> queries)) {
            return loads;
        }
        double total = 0;
        for (Object q : queries) {
            total += q instanceof Map<?, ?> m ? number(m, "nanos") : 0;
        }
        if (total <= 0) {
            return loads;
        }
        for (Object q : queries) {
            if (q instanceof Map<?, ?> m) {
                loads.put(new Key(String.valueOf(m.get("label")), String.valueOf(m.get("sql"))),
                        new QueryChange.Load(number(m, "statements") / requests, medianMs * number(m, "nanos") / total));
            }
        }
        return loads;
    }

    /** Requests one execution of the workload stands for: the parameter sets of its first statement, 1 without. */
    private static int parameterSets(Map<String, Object> evidence) {
        return evidence.get("statements") instanceof List<?> statements && !statements.isEmpty()
                && statements.getFirst() instanceof Map<?, ?> first
                && first.get("parameterSets") instanceof Number sets ? Math.max(1, sets.intValue()) : 1;
    }

    private static double number(Map<?, ?> query, String key) {
        return query.get(key) instanceof Number n ? n.doubleValue() : 0;
    }
}
