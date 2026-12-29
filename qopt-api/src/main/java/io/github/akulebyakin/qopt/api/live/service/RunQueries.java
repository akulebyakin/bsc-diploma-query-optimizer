package io.github.akulebyakin.qopt.api.live.service;

import java.time.Instant;
import java.util.List;

/**
 * Queries inside the runs of one endpoint (ADR 0101). A run is an HTTP request or one execution of background work.
 *
 * @param runs     the newest runs of the period, which {@code average} is over
 * @param average  queries of these runs in the order of execution
 * @param recorded single runs: the typical one and the slowest one; empty without runs
 * @param latest   the last runs, the newest first
 */
public record RunQueries(int runs, List<AverageQuery> average, int omittedQueries, List<RecordedRun> recorded,
        List<LatestRun> latest) {

    /**
     * One of the last runs.
     *
     * @param durationNs null when the collector did not measure it
     */
    public record LatestRun(Instant startedAt, Long durationNs, long databaseNs, long queries) {
    }

    /**
     * One query over all runs.
     *
     * @param shareOfRuns runs that executed it / all runs
     * @param executions  mean executions in the runs that executed it
     * @param durationNs  mean time per run, over all runs, so that the queries add up to the database time
     * @param rowsRead    mean rows of one execution; null when not counted
     */
    public record AverageQuery(String sql, String place, double shareOfRuns, double executions, double durationNs,
            Double rowsRead) {
    }

    /** Which run was chosen. */
    public enum RunChoice { TYPICAL, SLOWEST }

    /**
     * One recorded run.
     *
     * @param durationNs     null when the collector did not measure it
     * @param omittedQueries queries left out because there were too many; those with the least time
     */
    public record RecordedRun(RunChoice choice, Instant startedAt, Long durationNs, List<RunQuery> queries,
            int omittedQueries) {
    }

    /** One query of a recorded run with the times at which it ran. */
    public record RunQuery(String sql, String place, long executions, long durationNs, Double rowsRead,
            List<Bar> bars) {
    }

    /** When executions of the query ran, from the start of the run; executions closer than can be drawn are one. */
    public record Bar(long startNs, long endNs) {
    }
}
