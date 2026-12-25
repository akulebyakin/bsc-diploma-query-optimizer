package io.github.akulebyakin.qopt.worker.analysis;

import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Extracts sequential scans from {@code EXPLAIN (FORMAT JSON)} output (US2.2). */
public final class PlanParser {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * A {@code Seq Scan} node: schema (only with {@code VERBOSE}, else null), relation name, alias, estimated output
     * rows of all processes together (a parallel plan prints them per process), filter or null.
     */
    public record SeqScan(String schema, String relation, String alias, double planRows, String filter) {
    }

    private PlanParser() {
    }

    public static List<SeqScan> seqScans(String explainJson) {
        JsonNode root = JSON.readTree(explainJson);
        List<SeqScan> scans = new ArrayList<>();
        for (JsonNode statement : root) {
            collect(statement.get("Plan"), 1, scans);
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
    private static void collect(JsonNode node, double processes, List<SeqScan> scans) {
        if (node == null || node.isNull()) {
            return;
        }
        if ("Seq Scan".equals(text(node, "Node Type")) && node.hasNonNull("Relation Name")) {
            scans.add(new SeqScan(text(node, "Schema"), text(node, "Relation Name"), text(node, "Alias"),
                    node.path("Plan Rows").asDouble()
                            * (node.path("Parallel Aware").asBoolean(false) ? processes : 1), text(node, "Filter")));
        }
        int workers = node.path("Workers Planned").asInt(0);
        double below = workers > 0 ? workers + Math.max(0, 1 - 0.3 * workers) : processes;
        JsonNode children = node.get("Plans");
        if (children != null) {
            for (JsonNode child : children) {
                collect(child, below, scans);
            }
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }
}
