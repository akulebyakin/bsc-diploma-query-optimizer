package io.github.akulebyakin.qopt.api.fixplan.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.fixplan.persistence.EndpointLoad;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;

/**
 * Requests of the fix's endpoint before and after the change of the code.
 *
 * @param after null before the code was changed and while no new request came
 */
public record LiveCheck(Load before, Load after, Result result) {

    /** A change of at least 10 % counts, as in the trace of a problem (ADR 0065). */
    static final double QUERIES_TOLERANCE = 0.10;
    /** Time varies more than counts: an index has to save at least 20 %. */
    static final double TIME_TOLERANCE = 0.20;
    /** An index is judged after this many executions of the statement. */
    static final int MIN_EXECUTIONS = 5;

    /** What the new requests show. */
    public enum Result {
        /** No or not enough new requests. */
        WAITING,
        WORKS,
        NO_CHANGE
    }

    /**
     * @param queriesPerRequest        all statements of one request
     * @param problemQueriesPerRequest executions of the problem's statement in one request
     * @param problemQueryMs           time of one execution of that statement, null when it did not run
     */
    public record Load(long requests, double queriesPerRequest, double problemQueriesPerRequest,
            Double problemQueryMs) {

        static Load of(EndpointLoad load) {
            if (load == null || load.requests() == 0) {
                return null;
            }
            double requests = load.requests();
            return new Load(load.requests(), load.statements() / requests, load.executions() / requests,
                    load.executions() == 0 ? null : load.durationNs() / 1e6 / load.executions());
        }
    }

    /** @param since start of the changed application, null before the change */
    static LiveCheck of(RecommendationKind kind, EndpointLoad before, Instant since, EndpointLoad after) {
        Load b = Load.of(before);
        Load a = since == null ? null : Load.of(after);
        return new LiveCheck(b, a, b == null || a == null ? Result.WAITING : judge(kind, b, after, a));
    }

    private static Result judge(RecommendationKind kind, Load before, EndpointLoad after, Load a) {
        if (kind == RecommendationKind.CREATE_INDEX) {
            // an index leaves the number of queries as it is and makes each one faster
            if (after.executions() < MIN_EXECUTIONS || before.problemQueryMs() == null) {
                return Result.WAITING;
            }
            return a.problemQueryMs() <= before.problemQueryMs() * (1 - TIME_TOLERANCE) ? Result.WORKS
                    : Result.NO_CHANGE;
        }
        return a.problemQueriesPerRequest() < before.problemQueriesPerRequest() * (1 - QUERIES_TOLERANCE)
                ? Result.WORKS : Result.NO_CHANGE;
    }
}
