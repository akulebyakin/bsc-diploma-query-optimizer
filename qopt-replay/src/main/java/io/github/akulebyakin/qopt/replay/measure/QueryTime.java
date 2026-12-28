package io.github.akulebyakin.qopt.replay.measure;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How often a query ran and the time it took (ADR 0108). The time of a statement lasts from the call before it to the
 * next statement, so it holds the injected latency and the reading of its result, and the times add up to nearly the
 * wall time of the run.
 *
 * @param statements how often it was sent
 * @param nanos      time of all of them
 */
public record QueryTime(String label, String sql, long statements, long nanos) {

    /** Sums per query over the measured runs of a variant, divided by the workload executions of those runs. */
    public static List<QueryTime> perExecution(List<RunRecord> runs, Variant variant) {
        Map<ReplayedQuery, long[]> sums = new LinkedHashMap<>();
        long executions = 0;
        for (RunRecord run : runs) {
            if (run.warmup() || run.variant() != variant) {
                continue;
            }
            executions += run.repetitions();
            for (QueryTime q : run.sample().queries()) {
                long[] sum = sums.computeIfAbsent(new ReplayedQuery(q.label(), q.sql()), k -> new long[2]);
                sum[0] += q.statements();
                sum[1] += q.nanos();
            }
        }
        List<QueryTime> result = new ArrayList<>();
        for (Map.Entry<ReplayedQuery, long[]> e : sums.entrySet()) {
            result.add(new QueryTime(e.getKey().label(), e.getKey().sql(), e.getValue()[0] / executions,
                    e.getValue()[1] / executions));
        }
        return result;
    }
}
