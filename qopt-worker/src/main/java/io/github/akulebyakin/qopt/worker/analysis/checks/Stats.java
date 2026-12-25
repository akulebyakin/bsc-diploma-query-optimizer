package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Counting helpers of the checks. */
final class Stats {

    private Stats() {
    }

    static double median(List<Integer> values) {
        List<Integer> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        if (n % 2 == 1) {
            return sorted.get(n / 2).doubleValue();
        }
        return (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
    }

    static int max(List<Integer> values) {
        return Collections.max(values);
    }

    /** Most frequent key; ties go to the key seen first. Null for an empty map. */
    static <T> T mostFrequent(Map<T, Integer> counts) {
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

    /** A median as text: whole numbers without a fraction. */
    static String number(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    /** Label of a count of requests or runs. */
    static String units(String unit) {
        return "run".equals(unit) ? "Runs" : "Requests";
    }

    static double share(long part, Long total) {
        return total == null || total == 0 ? 0.0 : Math.min(1.0, (double) part / total);
    }
}
