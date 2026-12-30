package io.github.akulebyakin.qopt.api.live.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.api.problem.service.EndpointProblem;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionItem;
import io.github.akulebyakin.qopt.commons.reference.EndpointKind;

/**
 * Request times of a project over a period (operation {@code getEndpointAnalytics}).
 *
 * @param from           start of the period
 * @param to             end of the period, the moment of the answer
 * @param firstRequestAt start of the earliest request of the project; {@code null} before the first
 * @param total          all endpoints together
 * @param stepSeconds    length of one step of the series
 * @param series         steps with requests, oldest first
 * @param endpoints      endpoints with requests, the longest mean time first
 */
public record EndpointAnalytics(Instant from, Instant to, Instant firstRequestAt, Times total, long stepSeconds,
        List<Step> series, List<Endpoint> endpoints) {

    /**
     * Mean times of a group of requests. When some of them were measured, the means are over those only; otherwise the
     * response time is unknown and the database time is over all of them.
     *
     * @param requests          all requests
     * @param measured          requests with a known response time
     * @param responseNs        mean response time; {@code null} when none was measured
     * @param databaseNs        mean time in the database per request; {@code null} without requests
     * @param queriesPerRequest mean statements per request; {@code null} without requests
     */
    public record Times(long requests, long measured, Double responseNs, Double databaseNs,
            Double queriesPerRequest) {
    }

    /** Times of the requests that started in one step; {@code p95Ns} is {@code null} when none was measured. */
    public record Step(Instant at, Times times, Double p95Ns) {
    }

    /** Response times of an endpoint's measured requests; {@code p95Ns} is interpolated in the histogram. */
    public record Spread(long minNs, long maxNs, double p95Ns) {
    }

    /**
     * One endpoint.
     *
     * @param lastRequestAt start of its newest request; {@code null} when it is not known
     * @param spread      {@code null} when no request was measured
     * @param failed      requests that ended with an error; {@code null} when the application does not say (ADR 0113)
     * @param databaseNs  database time of all requests together
     * @param isNew       ran for the first time in the last week, in a project that is older than that
     * @param growth      how many times longer a request is in the database in the last day than in the week before;
     *                    {@code null} below {@link EndpointAnalyticsService#GROWTH}
     * @param problems    open problems of the endpoint
     * @param suggestions suggestions for these problems that were not rejected
     */
    public record Endpoint(String name, EndpointKind kind, Instant lastRequestAt, Times times, Spread spread, Long failed,
            long databaseNs, boolean isNew, Double growth, List<EndpointProblem> problems, List<SuggestionItem> suggestions) {
    }
}
