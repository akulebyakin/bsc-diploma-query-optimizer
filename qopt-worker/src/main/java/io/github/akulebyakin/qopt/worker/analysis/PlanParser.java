package io.github.akulebyakin.qopt.worker.analysis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Extracts sequential scans, with the join above them, from {@code EXPLAIN (FORMAT JSON)} output (US2.2). */
public final class PlanParser {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * A {@code Seq Scan} node: schema (only with {@code VERBOSE}, else null), relation name, alias, estimated output
     * rows of all processes together (a parallel plan prints them per process), filter or null, and the nearest join
     * that compares its columns or null.
     */
    public record SeqScan(String schema, String relation, String alias, double planRows, String filter, Join join) {

        public SeqScan(String schema, String relation, String alias, double planRows, String filter) {
            this(schema, relation, alias, planRows, filter, null);
        }
    }

    /**
     * The join above a scan.
     *
     * @param columns   columns of the scanned table that are compared with a column of another table
     * @param otherRows estimated rows of the other input: how often an index on the columns would be searched
     * @param rows      estimated rows of the join's result
     */
    public record Join(List<FilterPredicates.Predicate> columns, double otherRows, double rows) {
    }

    /** A join node above the current node: its conditions, its estimated rows and those of its other input. */
    private record JoinNode(List<String> conditions, double otherRows, double rows) {
    }

    private static final List<String> JOIN_CONDITIONS = List.of("Hash Cond", "Merge Cond", "Join Filter");

    private PlanParser() {
    }

    public static List<SeqScan> seqScans(String explainJson) {
        JsonNode root = JSON.readTree(explainJson);
        List<SeqScan> scans = new ArrayList<>();
        for (JsonNode statement : root) {
            collect(statement.get("Plan"), 1, new ArrayDeque<>(), scans);
        }
        return scans;
    }

    /**
     * Estimated rows of the plan's top node ({@code Plan Rows} of the first statement), the planner's estimate of the
     * result size; 0 when the plan has no top node.
     */
    public static double rootRows(String explainJson) {
        JsonNode root = JSON.readTree(explainJson);
        for (JsonNode statement : root) {
            JsonNode plan = statement.get("Plan");
            if (plan != null && !plan.isNull()) {
                return plan.path("Plan Rows").asDouble();
            }
        }
        return 0;
    }

    /**
     * {@code processes}: what the planner divided the rows of a parallel scan by, from the {@code Gather} above it:
     * the workers plus the share of the leader (1 - 0.3 per worker, {@code get_parallel_divisor}).
     */
    private static void collect(JsonNode node, double processes, Deque<JoinNode> joins, List<SeqScan> scans) {
        if (node == null || node.isNull()) {
            return;
        }
        if ("Seq Scan".equals(text(node, "Node Type")) && node.hasNonNull("Relation Name")) {
            double rows = node.path("Plan Rows").asDouble()
                    * (node.path("Parallel Aware").asBoolean(false) ? processes : 1);
            String alias = text(node, "Alias");
            String filter = text(node, "Filter");
            scans.add(new SeqScan(text(node, "Schema"), text(node, "Relation Name"), alias, rows, filter,
                    join(alias, filter, rows, joins)));
        }
        int workers = node.path("Workers Planned").asInt(0);
        double below = workers > 0 ? workers + Math.max(0, 1 - 0.3 * workers) : processes;
        JsonNode children = node.get("Plans");
        if (children != null) {
            for (JsonNode child : children) {
                JoinNode join = joinAbove(node, child, children, below);
                if (join != null) {
                    joins.push(join);
                }
                collect(child, below, joins, scans);
                if (join != null) {
                    joins.pop();
                }
            }
        }
    }

    /** The node as a join above {@code child}; null when it is no join or the child is a subplan of it. */
    private static JoinNode joinAbove(JsonNode node, JsonNode child, JsonNode children, double processes) {
        List<String> conditions = JOIN_CONDITIONS.stream().map(name -> text(node, name)).filter(Objects::nonNull)
                .toList();
        if (conditions.isEmpty() || !isJoinInput(child)) {
            return null;
        }
        double other = 0;
        for (JsonNode sibling : children) {
            if (sibling != child && isJoinInput(sibling)) {
                other = sibling.path("Plan Rows").asDouble() * processes;
            }
        }
        return new JoinNode(conditions, other, node.path("Plan Rows").asDouble() * processes);
    }

    private static boolean isJoinInput(JsonNode child) {
        String relationship = text(child, "Parent Relationship");
        return "Outer".equals(relationship) || "Inner".equals(relationship);
    }

    /**
     * The nearest join whose condition names the scan's columns. A filter that compares them with another table (a
     * correlated subquery) counts too: the scan then runs once per outer row and returns {@code planRows} each time.
     */
    private static Join join(String alias, String filter, double planRows, Deque<JoinNode> joins) {
        List<FilterPredicates.Predicate> correlated = FilterPredicates.joinColumns(filter, alias);
        if (!correlated.isEmpty()) {
            return new Join(correlated, 1, planRows);
        }
        for (JoinNode node : joins) {
            List<FilterPredicates.Predicate> columns = node.conditions().stream()
                    .flatMap(c -> FilterPredicates.joinColumns(c, alias).stream()).distinct().toList();
            if (!columns.isEmpty()) {
                return new Join(columns, node.otherRows(), node.rows());
            }
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }
}
