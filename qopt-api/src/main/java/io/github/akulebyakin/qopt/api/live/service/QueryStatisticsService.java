package io.github.akulebyakin.qopt.api.live.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.live.persistence.EndpointTimeReads;
import io.github.akulebyakin.qopt.api.live.persistence.QueryStatisticsReads;
import io.github.akulebyakin.qopt.api.live.persistence.QueryStatisticsReads.EndpointBucket;
import io.github.akulebyakin.qopt.api.live.persistence.QueryStatisticsReads.Order;
import io.github.akulebyakin.qopt.api.live.persistence.QueryStatisticsReads.QueryBucket;
import io.github.akulebyakin.qopt.api.live.persistence.QueryStatisticsReads.QueryProblem;
import io.github.akulebyakin.qopt.api.live.persistence.QueryStatisticsReads.Range;
import io.github.akulebyakin.qopt.api.live.persistence.QueryStatisticsReads.StepSums;
import io.github.akulebyakin.qopt.api.live.persistence.QueryStatisticsReads.Sums;
import io.github.akulebyakin.qopt.api.live.service.EndpointAnalyticsService.Window;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.Endpoint;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.Execution;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.Figures;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.Latest;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.LatestQuery;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.Origin;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.Problem;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.Query;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.Queue;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.Runs;
import io.github.akulebyakin.qopt.api.live.service.QueryStatistics.Step;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which queries run, how often and how long, and what runs them (ADR 0112). Everything comes from what the collector
 * sends already. A fixed number of statements for any period.
 */
@Service
public class QueryStatisticsService {

    /** Up to this length single statements are read; a day has too many of them, so it reads the hourly totals. */
    static final Duration SINGLE_STATEMENTS = Duration.ofHours(1);
    /** Queries of one answer. */
    static final int MAX_QUERIES = 50;
    /** Time that the single executions of an answer cover. */
    static final Duration LATEST = Duration.ofMinutes(1);
    /** A lag is read every 10 seconds, or with each heartbeat (every minute) when nothing else is sent. */
    static final Duration QUEUES = Duration.ofMinutes(3);

    private final QueryStatisticsReads reads;
    private final ProjectService projects;
    private final Clock clock;

    public QueryStatisticsService(QueryStatisticsReads reads, ProjectService projects, Clock clock) {
        this.reads = reads;
        this.projects = projects;
        this.clock = clock;
    }

    /**
     * Statistics of a project. The origin and the endpoint narrow the list of queries only, so that the other figures
     * stay the whole that a part is compared with.
     *
     * @param source   {@code APPLICATION} or {@code TESTS}; {@code null} = both
     * @param origin   {@code null} = all
     * @param endpoint only this endpoint; {@code null} = all
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public QueryStatistics statistics(long projectId, AnalyticsPeriod period, String source, QueryOrigin origin,
            String endpoint, QuerySort sort) {
        projects.requireExists(projectId);
        Instant now = clock.instant();
        Window window = Window.of(period, reads.firstHour(projectId).orElse(null), now, SINGLE_STATEMENTS);
        Range range = new Range(projectId, window.from(), window.hourly(), source);
        List<EndpointBucket> endpoints = reads.byEndpoint(range);
        Latest latest = latest(projectId, now, source, origin == null ? null : origin.name());
        List<Runs> runs = reads.outcomes(range).stream()
                .map(o -> new Runs(QueryOrigin.valueOf(o.origin()), o.runs(), o.failed(), o.retried(),
                        o.waits() == 0 ? null : (double) o.waitedNs() / o.waits()))
                .toList();
        List<Queue> queues = reads.queues(projectId, now.minus(QUEUES)).stream()
                .map(q -> new Queue(q.group(), q.topic(), q.messages(), q.reportedAt())).toList();
        if (endpoints.isEmpty()) {
            return new QueryStatistics(window.from(), now, figures(List.of()), window.stepSeconds(), List.of(),
                    List.of(), List.of(), 0, latest, runs, queues);
        }
        List<StepSums> steps = reads.byTime(range, window.stepSeconds(), window.steps());
        List<QueryBucket> queries = reads.queries(range, origin == null ? null : origin.name(), endpoint,
                switch (sort) {
                    case TIME -> Order.TOTAL_TIME;
                    case SLOWEST -> Order.MEAN_TIME;
                    case FREQUENT -> Order.EXECUTIONS;
                }, MAX_QUERIES);
        List<Query> shown = queries(projectId, queries);
        return new QueryStatistics(window.from(), now, figures(endpoints.stream().map(EndpointBucket::sums).toList()),
                window.stepSeconds(), series(steps, window), origins(endpoints, steps, window), shown,
                queries.isEmpty() ? 0 : queries.getFirst().queries() - shown.size(), latest,
                runs, queues);
    }

    /** The last minute; when nothing ran in it, the minute that ends with the last execution. */
    private Latest latest(long projectId, Instant now, String source, String origin) {
        Instant to = now;
        List<QueryStatisticsReads.Execution> found = reads.latest(projectId, now.minus(LATEST), now, source, origin);
        if (found.isEmpty()) {
            to = reads.last(projectId, source, origin).filter(last -> last.isBefore(now)).orElse(now);
            found = to.equals(now) ? found : reads.latest(projectId, to.minus(LATEST), to, source, origin);
        }
        Map<LatestQuery, Integer> queries = new LinkedHashMap<>();
        List<Execution> shown = found.stream().map(e -> {
            LatestQuery query = new LatestQuery(e.sql(), QueryOrigin.valueOf(e.origin()), e.endpoint());
            queries.putIfAbsent(query, queries.size());
            return new Execution(e.id(), e.at(), e.durationNs(), e.failed(), queries.get(query));
        }).toList();
        return new Latest(to.minus(LATEST), to, found.isEmpty() ? 0 : found.getFirst().executions(),
                List.copyOf(queries.keySet()), shown);
    }

    private static List<Origin> origins(List<EndpointBucket> buckets, List<StepSums> steps, Window window) {
        Map<String, List<StepSums>> series = steps.stream().collect(Collectors.groupingBy(StepSums::origin));
        return grouped(buckets, EndpointBucket::origin).stream()
                .map(of -> new Origin(QueryOrigin.valueOf(of.getFirst().origin()),
                        figures(of.stream().map(EndpointBucket::sums).toList()),
                        series(series.getOrDefault(of.getFirst().origin(), List.of()), window),
                        grouped(of, b -> Objects.requireNonNullElse(b.endpoint(), "")).stream()
                                .map(e -> new Endpoint(e.getFirst().endpoint(),
                                        figures(e.stream().map(EndpointBucket::sums).toList())))
                                .sorted(Comparator.comparingLong((Endpoint e) -> e.figures().durationNs()).reversed())
                                .toList()))
                .sorted(Comparator.comparingLong((Origin o) -> o.figures().durationNs()).reversed())
                .toList();
    }

    /** Steps of all given origins together. */
    private static List<Step> series(List<StepSums> steps, Window window) {
        return steps.stream().collect(Collectors.groupingBy(StepSums::step, TreeMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(e -> new Step(window.from().plusSeconds(e.getKey() * window.stepSeconds()),
                        e.getValue().stream().mapToLong(StepSums::executions).sum(),
                        e.getValue().stream().mapToLong(StepSums::failed).sum(),
                        e.getValue().stream().mapToLong(StepSums::durationNs).sum()))
                .toList();
    }

    private List<Query> queries(long projectId, List<QueryBucket> buckets) {
        List<QueryProblem> problems = reads.problems(projectId,
                buckets.stream().map(QueryBucket::fingerprintId).distinct().toList());
        return grouped(buckets, QueryBucket::rank).stream().map(of -> {
            QueryBucket q = of.getFirst();
            long counted = of.stream().mapToLong(QueryBucket::rowsCounted).sum();
            return new Query(q.fingerprintId(), q.sql(), QueryOrigin.valueOf(q.origin()), q.endpoint(), q.place(),
                    figures(of.stream().map(QueryBucket::sums).toList()),
                    counted == 0 ? null : (double) of.stream().mapToLong(QueryBucket::rowsRead).sum() / counted,
                    problems.stream()
                            .filter(p -> p.fingerprintId() == q.fingerprintId()
                                    && Objects.equals(p.endpointId(), q.endpointId()))
                            .map(p -> new Problem(p.id(), ProblemType.valueOf(p.type()))).toList());
        }).toList();
    }

    private static <T, K> Collection<List<T>> grouped(List<T> rows, Function<T, K> key) {
        return rows.stream().collect(Collectors.groupingBy(key, LinkedHashMap::new, Collectors.toList())).values();
    }

    /** Figures over the duration buckets of several groups; the percentile as for requests (ADR 0076). */
    static Figures figures(List<Sums> parts) {
        List<EndpointTimeReads.Sums> histogram = parts.stream()
                .collect(Collectors.groupingBy(Sums::bucket, TreeMap::new, Collectors.toList())).values().stream()
                .map(same -> new EndpointTimeReads.Sums(same.stream().mapToLong(Sums::executions).sum(),
                        same.stream().mapToLong(Sums::durationNs).sum(), 0, 0,
                        same.stream().mapToLong(Sums::minNs).min().orElseThrow(),
                        same.stream().mapToLong(Sums::maxNs).max().orElseThrow()))
                .toList();
        EndpointAnalytics.Spread spread = EndpointAnalyticsService.spread(histogram);
        return new Figures(parts.stream().mapToLong(Sums::executions).sum(),
                parts.stream().mapToLong(Sums::failed).sum(), parts.stream().mapToLong(Sums::durationNs).sum(),
                spread == null ? 0 : spread.p95Ns(), spread == null ? 0 : spread.maxNs());
    }
}
