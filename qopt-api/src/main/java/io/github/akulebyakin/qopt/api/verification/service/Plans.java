package io.github.akulebyakin.qopt.api.verification.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reads query plans from the stored evidence of a verification (keys {@code beforePlans} and {@code afterPlans}: lists
 * of objects with {@code label}, {@code sql} and {@code json}, docs/database/design.md section 3.4).
 */
final class Plans {

    private Plans() {
    }

    /** The {@code json} text of the first plan under the key, or null when none was recorded. */
    static String first(Map<String, Object> evidence, String key) {
        List<Map<?, ?>> plans = list(evidence, key);
        return plans.isEmpty() ? null : text(plans.getFirst(), "json");
    }

    /** Every recorded plan before with the plan at the same position after (ADR 0043); empty when none. */
    static List<PlanPair> pairs(Map<String, Object> evidence) {
        List<Map<?, ?>> before = list(evidence, "beforePlans");
        List<Map<?, ?>> after = list(evidence, "afterPlans");
        List<PlanPair> pairs = new ArrayList<>();
        for (int i = 0; i < Math.max(before.size(), after.size()); i++) {
            Map<?, ?> b = i < before.size() ? before.get(i) : Map.of();
            Map<?, ?> a = i < after.size() ? after.get(i) : Map.of();
            pairs.add(new PlanPair(label(text(b, "label"), text(a, "label"), i), text(b, "sql"), text(a, "sql"),
                    text(b, "json"), text(a, "json")));
        }
        return List.copyOf(pairs);
    }

    private static String label(String before, String after, int index) {
        if (before == null && after == null) {
            return "plan " + (index + 1);
        }
        if (before == null || after == null || before.equals(after)) {
            return Objects.requireNonNullElse(before, after);
        }
        return before + " -> " + after;
    }

    private static List<Map<?, ?>> list(Map<String, Object> evidence, String key) {
        if (evidence == null || !(evidence.get(key) instanceof List<?> plans)) {
            return List.of();
        }
        return plans.stream().filter(Map.class::isInstance).<Map<?, ?>>map(p -> (Map<?, ?>) p).toList();
    }

    private static String text(Map<?, ?> plan, String key) {
        Object value = plan.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
