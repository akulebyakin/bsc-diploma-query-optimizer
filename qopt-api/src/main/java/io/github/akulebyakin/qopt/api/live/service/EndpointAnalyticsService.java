package io.github.akulebyakin.qopt.api.live.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.live.persistence.EndpointTimeReads;
import io.github.akulebyakin.qopt.api.live.persistence.EndpointTimeReads.EndpointBucket;
import io.github.akulebyakin.qopt.api.live.persistence.EndpointTimeReads.History;
import io.github.akulebyakin.qopt.api.live.persistence.EndpointTimeReads.Range;
import io.github.akulebyakin.qopt.api.live.persistence.EndpointTimeReads.StepSums;
import io.github.akulebyakin.qopt.api.live.persistence.EndpointTimeReads.Sums;
import io.github.akulebyakin.qopt.api.live.service.EndpointAnalytics.Endpoint;
import io.github.akulebyakin.qopt.api.live.service.EndpointAnalytics.Spread;
import io.github.akulebyakin.qopt.api.live.service.EndpointAnalytics.Step;
import io.github.akulebyakin.qopt.api.live.service.EndpointAnalytics.Times;
import io.github.akulebyakin.qopt.api.problem.service.EndpointProblem;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionItem;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.commons.reference.EndpointKind;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Analytics of the Live page (ADR 0076): how long the requests of each endpoint take, how much of it is the database,
 * and which open problems and suggestions the endpoint has. A fixed number of statements for any period.
 */
@Service
public class EndpointAnalyticsService {

    /** Up to this length single requests are read; longer periods use the hourly totals. */
    static final Duration SINGLE_REQUESTS = Duration.ofHours(24);
    /** Steps of the series of "all time". */
    static final int STEPS = 24;
    /** The database time per request has to grow at least this many times to be reported, and by {@link #GROWTH_NS}. */
    static final double GROWTH = 2;
    private static final double GROWTH_NS = 10_000_000;
    /** Requests of the week before that the growth is measured against, at least. */
    private static final int GROWTH_REQUESTS = 3;
    private static final Duration WEEK = Duration.ofDays(7);
    private static final double PERCENTILE = 0.95;

    private final EndpointTimeReads reads;
    private final ProjectService projects;
    private final ProblemService problems;
    private final SuggestionService suggestions;
    private final Clock clock;

    public EndpointAnalyticsService(EndpointTimeReads reads, ProjectService projects, ProblemService problems,
            SuggestionService suggestions, Clock clock) {
        this.reads = reads;
        this.projects = projects;
        this.problems = problems;
        this.suggestions = suggestions;
        this.clock = clock;
    }

    /**
     * Analytics of a project.
     *
     * @param source   {@code APPLICATION} or {@code TESTS}; {@code null} = both
     * @param kind     kind of work; {@code null} = all
     * @param endpoint only this endpoint; {@code null} = all
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public EndpointAnalytics analytics(long projectId, AnalyticsPeriod period, String source, EndpointKind kind,
            String endpoint) {
        projects.requireExists(projectId);
        Instant now = clock.instant();
        Instant first = reads.firstRequestAt(projectId).orElse(null);
        Window window = Window.of(period, first, now);
        Range range = new Range(projectId, window.from(), window.hourly(), source, kind == null ? null : kind.name(),
                endpoint);

        Map<String, List<EndpointBucket>> buckets = reads.byEndpoint(range).stream()
                .collect(Collectors.groupingBy(EndpointBucket::endpoint, LinkedHashMap::new, Collectors.toList()));
        Map<String, List<EndpointProblem>> found = buckets.isEmpty() ? Map.of()
                : problems.openProblemsAtEndpoints(projectId).stream()
                        .collect(Collectors.groupingBy(EndpointProblem::endpoint));
        List<SuggestionItem> fixes = found.isEmpty() ? List.of() : suggestions.currentSuggestions(projectId);
        Instant day = now.minus(SINGLE_REQUESTS).truncatedTo(ChronoUnit.HOURS);
        Instant week = day.minus(WEEK);
        boolean settled = first != null && first.isBefore(week);
        Map<String, History> history = buckets.isEmpty() ? Map.of()
                : reads.history(projectId, source, day, week).stream()
                        .collect(Collectors.toMap(History::endpoint, Function.identity()));
        Map<String, Instant> last = buckets.isEmpty() ? Map.of() : reads.lastRequests(projectId, source);
        List<Endpoint> endpoints = buckets.entrySet().stream()
                .map(e -> endpoint(e.getKey(), e.getValue(), found.getOrDefault(e.getKey(), List.of()), fixes,
                        history.get(e.getKey()), settled, last.get(e.getKey())))
                .sorted(Comparator.comparingDouble(EndpointAnalyticsService::meanNs).reversed())
                .toList();
        Times total = times(buckets.values().stream().flatMap(List::stream)
                .map(b -> new Part(b.bucket() >= 0, b.sums())).toList());
        return new EndpointAnalytics(window.from(), now, first, total, window.stepSeconds(),
                buckets.isEmpty() ? List.of() : series(range, window), endpoints);
    }

    private List<Step> series(Range range, Window window) {
        Map<Integer, List<StepSums>> steps = reads.byTime(range, window.stepSeconds(), window.steps()).stream()
                .collect(Collectors.groupingBy(StepSums::step, TreeMap::new, Collectors.toList()));
        return steps.entrySet().stream().map(e -> {
            Spread spread = spread(e.getValue().stream().filter(s -> s.bucket() >= 0).map(StepSums::sums).toList());
            return new Step(window.from().plusSeconds(e.getKey() * window.stepSeconds()),
                    times(e.getValue().stream().map(s -> new Part(s.bucket() >= 0, s.sums())).toList()),
                    spread == null ? null : spread.p95Ns());
        }).toList();
    }

    private static Endpoint endpoint(String name, List<EndpointBucket> buckets, List<EndpointProblem> problems,
            List<SuggestionItem> fixes, History history, boolean settled, Instant lastRequestAt) {
        Set<Long> ids = problems.stream().map(EndpointProblem::id).collect(Collectors.toSet());
        return new Endpoint(name, EndpointKind.of(name), lastRequestAt, times(buckets.stream().map(b -> new Part(b.bucket() >= 0, b.sums())).toList()),
                spread(buckets.stream().filter(b -> b.bucket() >= 0).map(EndpointBucket::sums).toList()),
                buckets.stream().allMatch(b -> b.outcomes() == 0) ? null
                        : (Long) buckets.stream().mapToLong(EndpointBucket::failed).sum(),
                buckets.stream().mapToLong(b -> b.sums().databaseNs()).sum(),
                settled && history != null && history.isNew(), growth(history), problems,
                fixes.stream().filter(f -> f.problemIds().stream().anyMatch(ids::contains)).toList());
    }

    static Double growth(History h) {
        if (h == null || h.requests() == 0 || h.requestsBefore() < GROWTH_REQUESTS || h.databaseNsBefore() == 0) {
            return null;
        }
        double now = (double) h.databaseNs() / h.requests();
        double before = (double) h.databaseNsBefore() / h.requestsBefore();
        return now >= GROWTH * before && now - before >= GROWTH_NS ? now / before : null;
    }

    private static double meanNs(Endpoint endpoint) {
        Times times = endpoint.times();
        return times.responseNs() != null ? times.responseNs() : times.databaseNs();
    }

    /** Totals of requests that were all measured, or all not. */
    record Part(boolean measured, Sums sums) {
    }

    static Times times(List<Part> parts) {
        long requests = parts.stream().mapToLong(p -> p.sums().requests()).sum();
        long measured = parts.stream().filter(Part::measured).mapToLong(p -> p.sums().requests()).sum();
        if (requests == 0) {
            return new Times(0, 0, null, null, null);
        }
        List<Sums> counted = parts.stream().filter(p -> p.measured() || measured == 0).map(Part::sums).toList();
        double n = measured > 0 ? measured : requests;
        return new Times(requests, measured,
                measured == 0 ? null : counted.stream().mapToLong(Sums::durationNs).sum() / n,
                counted.stream().mapToLong(Sums::databaseNs).sum() / n,
                counted.stream().mapToLong(Sums::statements).sum() / n);
    }

    /** Shortest, longest and 95th percentile; one element per duration bucket, in ascending order. */
    static Spread spread(List<Sums> measured) {
        if (measured.isEmpty()) {
            return null;
        }
        // nearest rank, counted from 0: with a few requests it is the slowest one, never a value below the mean
        double rank = Math.ceil(PERCENTILE * measured.stream().mapToLong(Sums::requests).sum()) - 1;
        double p95 = measured.getLast().maxNs();
        long before = 0;
        for (Sums bucket : measured) {
            if (rank < before + bucket.requests()) {
                double share = bucket.requests() == 1 ? 0 : Math.min(1, (rank - before) / (bucket.requests() - 1));
                p95 = bucket.minNs() + share * (bucket.maxNs() - bucket.minNs());
                break;
            }
            before += bucket.requests();
        }
        return new Spread(measured.getFirst().minNs(), measured.getLast().maxNs(), p95);
    }

    /** The time range of a period and the steps of its series. */
    record Window(Instant from, boolean hourly, long stepSeconds, int steps) {

        static Window of(AnalyticsPeriod period, Instant first, Instant now) {
            return of(period, first, now, SINGLE_REQUESTS);
        }

        /** @param single the longest period that is read row by row instead of from the hourly totals */
        static Window of(AnalyticsPeriod period, Instant first, Instant now, Duration single) {
            if (period != AnalyticsPeriod.ALL) {
                boolean hourly = period.length().compareTo(single) > 0;
                Instant from = now.minus(period.length());
                return of(hourly ? from.truncatedTo(ChronoUnit.HOURS) : from, now, hourly, period.step().toSeconds());
            }
            Instant from = first == null || first.isAfter(now) ? now.minus(SINGLE_REQUESTS) : first;
            long seconds = Duration.between(from, now).toSeconds() + 1;
            if (seconds <= single.toSeconds()) {
                return of(from, now, false, Math.max(1, Math.ceilDiv(seconds, STEPS)));
            }
            Instant hour = from.truncatedTo(ChronoUnit.HOURS);
            long hours = Math.ceilDiv(Duration.between(hour, now).toSeconds(), 3600L);
            return of(hour, now, true, Math.ceilDiv(hours, STEPS) * 3600L);
        }

        private static Window of(Instant from, Instant now, boolean hourly, long stepSeconds) {
            return new Window(from, hourly, stepSeconds,
                    (int) Math.max(1, Math.ceilDiv(Duration.between(from, now).toSeconds(), stepSeconds)));
        }
    }
}
