package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Deterministic comparison of two {@code EXPLAIN (FORMAT JSON)} plans, written in Java so that the model explains a
 * difference the platform computed instead of reading raw plans (ADR 0046). For every table read on either side it
 * reports the access before and after (e.g. {@code Seq Scan -> Index Scan using owners_last_name_idx}); it also
 * reports the root's total cost and, for plans recorded with {@code ANALYZE} (ADR 0044), actual time. Conditions are
 * reduced to their shape: string and number literals become {@code ?}, because a replayed plan carries synthesized
 * parameter values and the assistant never sends values to a model.
 */
public final class PlanDiff {

    // possessive quantifiers: the literal pattern must not recurse once per character (SonarQube java:S5998)
    private static final Pattern STRING_LITERAL = Pattern.compile("'(?:[^']++|'')*+'");
    private static final Pattern NUMBER_LITERAL = Pattern.compile("(?<![\\w.$])-?\\d+(?:\\.\\d+)?(?![\\w.])");
    private static final int MAX_CONDITION = 200;

    private PlanDiff() {
    }

    /** One plan node in depth-first order. */
    public record Node(int depth, String type, String relation, String index, String join, double totalCost,
            double planRows, Double actualTimeMs, Double actualRows, Long loops, String condition) {

        /** One line for an outline, e.g. {@code Index Scan using i on owners (cost 12.1, rows 120)}. */
        public String line() {
            StringBuilder s = new StringBuilder("  ".repeat(depth)).append(type);
            if (join != null) {
                s.append(' ').append(join);
            }
            if (index != null) {
                s.append(" using ").append(index);
            }
            if (relation != null) {
                s.append(" on ").append(relation);
            }
            s.append(String.format(Locale.ROOT, " (cost %.1f, rows %.0f", totalCost, planRows));
            if (actualTimeMs != null) {
                s.append(String.format(Locale.ROOT, ", actual %.3f ms x %d loops", actualTimeMs,
                        loops == null ? Long.valueOf(1) : loops));
            }
            s.append(')');
            if (condition != null) {
                s.append(" [").append(condition).append(']');
            }
            return s.toString();
        }
    }

    /** Access of one table before and after; a side without the table is null. */
    public record Access(String relation, String before, String after) {

        public boolean changed() {
            return !Objects.equals(before, after);
        }
    }

    /** The comparison. */
    public record Result(List<Access> accesses, Double costBefore, Double costAfter, Double actualMsBefore,
            Double actualMsAfter, List<String> outlineBefore, List<String> outlineAfter) {

        /** One sentence per changed access, e.g. {@code owners: Seq Scan -> Index Scan using i}. */
        public List<String> changes() {
            return accesses.stream().filter(Access::changed).map(a -> a.relation() + ": "
                    + (a.before() == null ? "not read" : a.before()) + " -> "
                    + (a.after() == null ? "not read" : a.after())).toList();
        }
    }

    /** Nodes of a plan; empty for a missing or unreadable plan. */
    public static List<Node> nodes(String planJson, JsonMapper json) {
        if (planJson == null || planJson.isBlank()) {
            return List.of();
        }
        JsonNode root;
        try {
            root = json.readTree(planJson);
        } catch (JacksonException e) {
            return List.of();
        }
        JsonNode plan = root.isArray() ? root.path(0).path("Plan") : root.path("Plan");
        List<Node> nodes = new ArrayList<>();
        if (plan.isObject()) {
            walk(plan, 0, nodes);
        }
        return nodes;
    }

    public static Result compare(String beforeJson, String afterJson, JsonMapper json, int maxOutlineLines) {
        List<Node> before = nodes(beforeJson, json);
        List<Node> after = nodes(afterJson, json);
        Map<String, String> accessBefore = accesses(before);
        Map<String, String> accessAfter = accesses(after);
        List<Access> accesses = new ArrayList<>();
        for (Map.Entry<String, String> e : accessBefore.entrySet()) {
            accesses.add(new Access(e.getKey(), e.getValue(), accessAfter.get(e.getKey())));
        }
        for (Map.Entry<String, String> e : accessAfter.entrySet()) {
            if (!accessBefore.containsKey(e.getKey())) {
                accesses.add(new Access(e.getKey(), null, e.getValue()));
            }
        }
        return new Result(accesses, before.isEmpty() ? null : before.getFirst().totalCost(),
                after.isEmpty() ? null : after.getFirst().totalCost(),
                before.isEmpty() ? null : before.getFirst().actualTimeMs(),
                after.isEmpty() ? null : after.getFirst().actualTimeMs(), outline(before, maxOutlineLines),
                outline(after, maxOutlineLines));
    }

    static List<String> outline(List<Node> nodes, int maxLines) {
        List<String> lines = new ArrayList<>();
        for (Node n : nodes) {
            if (lines.size() == maxLines) {
                lines.add("... " + (nodes.size() - maxLines) + " more nodes");
                break;
            }
            lines.add(n.line());
        }
        return lines;
    }

    /** Relation -> access methods on it, in plan order, joined with " + ". */
    private static Map<String, String> accesses(List<Node> nodes) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Node n : nodes) {
            if (n.relation() == null) {
                continue;
            }
            String access = n.index() == null ? n.type() : n.type() + " using " + n.index();
            result.merge(n.relation(), access, (a, b) -> a.equals(b) ? a : a + " + " + b);
        }
        return result;
    }

    private static void walk(JsonNode plan, int depth, List<Node> out) {
        String relation = text(plan, "Relation Name");
        String schema = text(plan, "Schema");
        out.add(new Node(depth, text(plan, "Node Type"), relation == null || schema == null ? relation
                : schema + "." + relation, text(plan, "Index Name"), text(plan, "Join Type"),
                plan.path("Total Cost").asDouble(0), plan.path("Plan Rows").asDouble(0),
                number(plan, "Actual Total Time"), number(plan, "Actual Rows"),
                plan.path("Actual Loops").isNumber() ? plan.path("Actual Loops").asLong() : null, condition(plan)));
        for (JsonNode child : plan.path("Plans")) {
            walk(child, depth + 1, out);
        }
    }

    private static String condition(JsonNode plan) {
        for (String key : List.of("Index Cond", "Recheck Cond", "Hash Cond", "Merge Cond", "Join Filter", "Filter")) {
            String value = text(plan, key);
            if (value != null) {
                return key + ": " + mask(value);
            }
        }
        return null;
    }

    /** A condition without literals. */
    public static String mask(String condition) {
        String masked = NUMBER_LITERAL.matcher(STRING_LITERAL.matcher(condition).replaceAll("?")).replaceAll("?");
        return masked.length() <= MAX_CONDITION ? masked : masked.substring(0, MAX_CONDITION) + "...";
    }

    private static String text(JsonNode node, String key) {
        JsonNode value = node.path(key);
        return value.isString() && !value.asString().isBlank() ? value.asString() : null;
    }

    private static Double number(JsonNode node, String key) {
        JsonNode value = node.path(key);
        return value.isNumber() ? value.asDouble() : null;
    }
}
