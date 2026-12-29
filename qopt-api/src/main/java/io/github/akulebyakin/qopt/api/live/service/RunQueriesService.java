package io.github.akulebyakin.qopt.api.live.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.live.persistence.EndpointTimeReads;
import io.github.akulebyakin.qopt.api.live.persistence.RunQueryReads;
import io.github.akulebyakin.qopt.api.live.persistence.RunQueryReads.Executions;
import io.github.akulebyakin.qopt.api.live.persistence.RunQueryReads.QuerySums;
import io.github.akulebyakin.qopt.api.live.persistence.RunQueryReads.Run;
import io.github.akulebyakin.qopt.api.live.service.EndpointAnalyticsService.Window;
import io.github.akulebyakin.qopt.api.live.service.RunQueries.AverageQuery;
import io.github.akulebyakin.qopt.api.live.service.RunQueries.Bar;
import io.github.akulebyakin.qopt.api.live.service.RunQueries.LatestRun;
import io.github.akulebyakin.qopt.api.live.service.RunQueries.RecordedRun;
import io.github.akulebyakin.qopt.api.live.service.RunQueries.RunChoice;
import io.github.akulebyakin.qopt.api.live.service.RunQueries.RunQuery;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which queries run inside a request, job, listener or activity (ADR 0101). Everything comes from what the collector
 * sends already, so the application has no extra work.
 */
@Service
public class RunQueriesService {

    /** Runs the averages are over and the typical run is chosen from: the newest ones of the period. */
    static final int NEWEST_RUNS = 500;
    /** Runs listed with their time: enough to find the request that was just sent. */
    static final int LATEST_RUNS = 10;
    /** Queries of one list; an application that builds its SQL at run time could have thousands. */
    static final int MAX_QUERIES = 200;
    /** Parts of a run in which executions of one query are told apart; finer ones could not be drawn. */
    static final int PARTS = 400;

    private final RunQueryReads reads;
    private final EndpointTimeReads times;
    private final ProjectService projects;
    private final Clock clock;

    public RunQueriesService(RunQueryReads reads, EndpointTimeReads times, ProjectService projects, Clock clock) {
        this.reads = reads;
        this.times = times;
        this.projects = projects;
        this.clock = clock;
    }

    /**
     * Queries of an endpoint; without runs for an endpoint the project does not have.
     *
     * @param source {@code APPLICATION} or {@code TESTS}; {@code null} = both
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public RunQueries queries(long projectId, String endpoint, AnalyticsPeriod period, String source) {
        projects.requireExists(projectId);
        Window window = Window.of(period, times.firstRequestAt(projectId).orElse(null), clock.instant());
        Long endpointId = reads.endpointId(projectId, endpoint).orElse(null);
        List<Run> runs = endpointId == null ? List.of()
                : reads.newest(endpointId, window.from(), source, NEWEST_RUNS);
        if (runs.isEmpty()) {
            return new RunQueries(0, List.of(), 0, List.of(), List.of());
        }
        List<AverageQuery> average = reads.totals(projectId, runs.stream().map(Run::id).toList()).stream()
                .map(q -> average(q, runs.size())).toList();
        List<AverageQuery> shown = longest(average, AverageQuery::durationNs);
        Run slowest = slowest(projectId, endpointId, window, source).orElseGet(() -> byTime(runs).getLast());
        return new RunQueries(runs.size(), shown, average.size() - shown.size(),
                List.of(recorded(projectId, RunChoice.TYPICAL, typical(runs)),
                        recorded(projectId, RunChoice.SLOWEST, slowest)),
                runs.stream().limit(LATEST_RUNS)
                        .map(r -> new LatestRun(r.startedAt(), r.durationNs(), r.databaseNs(), r.queries())).toList());
    }

    private Optional<Run> slowest(long projectId, long endpointId, Window window, String source) {
        if (!window.hourly()) {
            return reads.slowest(endpointId, window.from(), Instant.parse("9999-01-01T00:00:00Z"), source);
        }
        return reads.slowestHour(projectId, endpointId, window.from(), source)
                .flatMap(hour -> reads.slowest(endpointId, hour, hour.plus(Duration.ofHours(1)), source));
    }

    /** The run of median duration; the shorter one of the two in the middle. */
    static Run typical(List<Run> runs) {
        List<Run> sorted = byTime(runs);
        return sorted.get((sorted.size() - 1) / 2);
    }

    /** Measured runs by their duration; when none was measured, all by their time in the database. */
    private static List<Run> byTime(List<Run> runs) {
        List<Run> measured = runs.stream().filter(r -> r.durationNs() != null)
                .sorted(Comparator.comparingLong(Run::durationNs)).toList();
        return measured.isEmpty() ? runs.stream().sorted(Comparator.comparingLong(Run::databaseNs)).toList()
                : measured;
    }

    private static AverageQuery average(QuerySums q, int runs) {
        return new AverageQuery(q.sql(), q.place(), (double) q.runs() / runs, (double) q.executions() / q.runs(),
                (double) q.durationNs() / runs, q.rowsRead());
    }

    private RecordedRun recorded(long projectId, RunChoice choice, Run run) {
        long length = run.durationNs() == null ? run.databaseNs() : run.durationNs();
        Collection<List<Executions>> queries = reads.ofRun(projectId, run, Math.max(1, length / PARTS)).stream()
                .collect(Collectors.groupingBy(Executions::query, LinkedHashMap::new, Collectors.toList())).values();
        List<RunQuery> all = queries.stream().map(RunQueriesService::query).toList();
        List<RunQuery> shown = longest(all, RunQuery::durationNs);
        return new RecordedRun(choice, run.startedAt(), run.durationNs(), shown, all.size() - shown.size());
    }

    private static RunQuery query(List<Executions> parts) {
        long counted = parts.stream().mapToLong(Executions::counted).sum();
        // the clocks of the run and of its statements are read one after the other: a start is never before the run
        List<Bar> bars = parts.stream().map(p -> new Bar(Math.max(0, p.startNs()), Math.max(0, p.endNs()))).toList();
        return new RunQuery(parts.getFirst().sql(), parts.getFirst().place(),
                parts.stream().mapToLong(Executions::executions).sum(),
                parts.stream().mapToLong(Executions::durationNs).sum(),
                counted == 0 ? null : (double) parts.stream().mapToLong(Executions::rowsRead).sum() / counted, bars);
    }

    /** The queries with the most time, still in the order of execution. */
    static <T> List<T> longest(List<T> queries, ToDoubleFunction<T> time) {
        if (queries.size() <= MAX_QUERIES) {
            return queries;
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < queries.size(); i++) {
            order.add(i);
        }
        Set<Integer> kept = order.stream()
                .sorted(Comparator.comparingDouble((Integer i) -> time.applyAsDouble(queries.get(i))).reversed())
                .limit(MAX_QUERIES).collect(Collectors.toSet());
        return order.stream().filter(kept::contains).map(queries::get).toList();
    }
}
