package io.github.akulebyakin.qopt.api.verification.service;

import java.util.List;
import java.util.Map;

/**
 * Reads a query plan from the stored evidence of a verification (key {@code beforePlans} or {@code afterPlans}: a list
 * of objects with {@code label} and {@code json}, docs/database/design.md section 3.4).
 */
final class Plans {

    private Plans() {
    }

    /** The {@code json} text of the first plan under the key, or null when none was recorded. */
    static String first(Map<String, Object> evidence, String key) {
        if (evidence == null || !(evidence.get(key) instanceof List<?> plans) || plans.isEmpty()) {
            return null;
        }
        if (plans.getFirst() instanceof Map<?, ?> plan && plan.get("json") != null) {
            return String.valueOf(plan.get("json"));
        }
        return null;
    }
}
