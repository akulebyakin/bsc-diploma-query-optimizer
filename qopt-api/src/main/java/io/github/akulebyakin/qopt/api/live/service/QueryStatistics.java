package io.github.akulebyakin.qopt.api.live.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

/**
 * Figures of the queries of a project over a period (operation {@code getQueryStatistics}, ADR 0112).
 *
 * @param from           start of the period
 * @param to             end of the period, the moment of the answer
 * @param total          all queries together
 * @param stepSeconds    length of one step of the series
 * @param series         steps with executions, oldest first
 * @param origins        what ran the queries, the most time first
 * @param queries        the first queries in the wanted order
 * @param omittedQueries queries of the filter that are not in {@code queries}
 * @param latest         single executions of the last minute with any
 * @param runs           how the requests and runs ended, per origin that says so (ADR 0113)
 * @param queues         unread messages of the Kafka topics, the most first; empty when nothing was reported lately
 */
public record QueryStatistics(Instant from, Instant to, Figures total, long stepSeconds, List<Step> series,
        List<Origin> origins, List<Query> queries, long omittedQueries, Latest latest,
        List<Runs> runs, List<Queue> queues) {

    /** Figures of a group of executions; {@code p95Ns} is interpolated in the histogram, 0 without executions. */
    public record Figures(long executions, long failed, long durationNs, double p95Ns, long maxNs) {
    }

    /** Executions that started in one step. */
    public record Step(Instant at, long executions, long failed, long durationNs) {
    }

    /** One technology that ran queries, with its endpoints or runs of work, the most time first. */
    public record Origin(QueryOrigin origin, Figures figures, List<Step> series, List<Endpoint> endpoints) {
    }

    /** Figures of the queries of one endpoint; {@code name} is {@code null} for statements outside any work. */
    public record Endpoint(String name, Figures figures) {
    }

    /**
     * The same query from the same place in the code and the same endpoint.
     *
     * @param id       of the query, the same for all its places and endpoints
     * @param endpoint {@code null} outside any work
     * @param place    {@code null} when unknown
     * @param rowsRead mean rows of one execution; {@code null} when not counted
     * @param problems open problems of this query at this endpoint
     */
    public record Query(long id, String sql, QueryOrigin origin, String endpoint, String place, Figures figures,
            Double rowsRead, List<Problem> problems) {
    }

    /**
     * Single executions of one minute: the last one, or the one before the last execution when nothing ran since.
     *
     * @param executions how many started in this minute; {@code shown} can have fewer
     * @param queries    what ran, each once
     * @param shown      oldest first
     */
    public record Latest(Instant from, Instant to, long executions, List<LatestQuery> queries, List<Execution> shown) {
    }

    /** A query of an endpoint; {@code endpoint} is {@code null} outside any work. */
    public record LatestQuery(String sql, QueryOrigin origin, String endpoint) {
    }

    /** One execution; {@code query} is the position of its query in {@code Latest.queries}. */
    public record Execution(long id, Instant at, long durationNs, boolean failed, int query) {
    }

    /**
     * Requests or runs of one origin.
     *
     * @param runs       with a known outcome
     * @param failed     responses of 500 or above and runs that ended with an exception
     * @param retried    attempts of Temporal activities after the first
     * @param meanWaitNs time in the task queue; {@code null} when unknown
     */
    public record Runs(QueryOrigin origin, long runs, long failed, long retried, Double meanWaitNs) {
    }

    /** Messages of a Kafka topic that a consumer group has not read, as of the last reading. */
    public record Queue(String group, String topic, long messages, Instant reportedAt) {
    }

    /** An open problem of a query. */
    public record Problem(long id, ProblemType type) {
    }
}
