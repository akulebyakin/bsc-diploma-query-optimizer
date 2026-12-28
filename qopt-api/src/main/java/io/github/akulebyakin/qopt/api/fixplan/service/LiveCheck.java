package io.github.akulebyakin.qopt.api.fixplan.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.fixplan.persistence.EndpointLoad;
import io.github.akulebyakin.qopt.api.fixplan.persistence.HeldTime;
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

    /** A held connection is judged after this many runs, and after enough of them to expect this many long holds. */
    static final int MIN_RUNS = 5;
    static final int EXPECTED_LONG_HOLDS = 3;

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
     * @param heldMedianMs             time a run kept a connection, 0 below 0.1 s; null unless the problem is about it
     * @param heldMaxMs                longest of these times
     */
    public record Load(long requests, double queriesPerRequest, double problemQueriesPerRequest,
            Double problemQueryMs, Double heldMedianMs, Double heldMaxMs) {

        static Load of(EndpointLoad load, HeldTime held) {
            if (load == null || load.requests() == 0) {
                return null;
            }
            double requests = load.requests();
            return new Load(load.requests(), load.statements() / requests, load.executions() / requests,
                    load.executions() == 0 ? null : load.durationNs() / 1e6 / load.executions(),
                    held == null ? null : held.medianNs() / 1e6, held == null ? null : held.maxNs() / 1e6);
        }
    }

    /** @param since start of the changed application, null before the change */
    static LiveCheck of(RecommendationKind kind, EndpointLoad before, Instant since, EndpointLoad after) {
        Load b = Load.of(before, null);
        Load a = since == null ? null : Load.of(after, null);
        return new LiveCheck(b, a, b == null || a == null ? Result.WAITING : judge(kind, b, after, a));
    }

    /**
     * Of a held connection (ADR 0098): a shorter hold changes neither the queries nor their time.
     *
     * @param since start of the changed application, null before the change
     */
    static LiveCheck ofHeldConnection(EndpointLoad before, HeldTime heldBefore, Instant since, EndpointLoad after,
                                      HeldTime heldAfter) {
        return new LiveCheck(Load.of(before, heldBefore), since == null ? null : Load.of(after, heldAfter),
                since == null ? Result.WAITING : judge(heldBefore, heldAfter));
    }

    private static Result judge(HeldTime before, HeldTime after) {
        double longShare = (double) before.longHolds() / before.runs();
        long needed = longShare == 0 ? MIN_RUNS
                : Math.max(MIN_RUNS, (long) Math.ceil(EXPECTED_LONG_HOLDS / longShare));
        if (after.runs() < needed) {
            return Result.WAITING;
        }
        // where most runs keep it long, the usual time has to fall; where few do, there have to be half as many
        boolean works = longShare >= 0.5 ? after.medianNs() <= before.medianNs() * (1 - TIME_TOLERANCE)
                : (double) after.longHolds() / after.runs() <= longShare / 2 && after.maxNs() < before.maxNs();
        return works ? Result.WORKS : Result.NO_CHANGE;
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
