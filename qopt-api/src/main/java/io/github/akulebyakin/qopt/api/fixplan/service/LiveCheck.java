package io.github.akulebyakin.qopt.api.fixplan.service;

import java.time.Instant;
import java.util.Set;

import io.github.akulebyakin.qopt.api.fixplan.persistence.EndpointLoad;
import io.github.akulebyakin.qopt.api.fixplan.persistence.HeldTime;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;

/**
 * Requests of the fix's endpoint before and after the change of the code.
 *
 * @param after null before the code was changed and while no new request came
 * @param seen  new requests, or where the time decides new executions of the statement, that count
 * @param needed how many of them the result needs
 * @param measure which of the numbers shows the effect
 */
public record LiveCheck(Load before, Load after, Result result, long seen, long needed, Measure measure) {

    /** A change of at least 10 % counts, as in the trace of a problem (ADR 0065). */
    static final double QUERIES_TOLERANCE = 0.10;
    /** Time varies more than counts: a faster statement has to save at least 20 %. */
    static final double TIME_TOLERANCE = 0.20;
    /** The time is judged after this many executions of the statement. */
    static final int MIN_EXECUTIONS = 5;

    /** A held connection is judged after this many runs, and after enough of them to expect this many long holds. */
    static final int MIN_RUNS = 5;
    static final int EXPECTED_LONG_HOLDS = 3;

    /** A fix that worked is called lost only after this many requests or executions: the first ones are cold. */
    static final int REQUESTS_OF_LOST_FIX = 3;
    static final int EXECUTIONS_OF_LOST_FIX = 20;

    /**
     * Problems of one slow statement: an index or a better condition makes it faster and a page or a cache makes it
     * rarer, so either is an effect (ADR 0111).
     */
    private static final Set<ProblemType> SLOW_STATEMENT = Set.of(ProblemType.FULL_SCAN, ProblemType.PAGE_COUNT_SCAN,
            ProblemType.UNBOUNDED_RESULT, ProblemType.FK_WITHOUT_INDEX);

    /** The number that shows the effect of a fix. */
    public enum Measure {
        /** Executions of the statement in one request. */
        QUERIES,
        /** Time of one execution of the statement. */
        TIME,
        /** Time a run keeps a connection. */
        CONNECTION
    }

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
    static LiveCheck of(ProblemType type, RecommendationKind kind, EndpointLoad before, Instant since,
                        EndpointLoad after) {
        Load b = Load.of(before, null);
        Load a = since == null ? null : Load.of(after, null);
        Measure measure = measure(type, kind, b, a);
        boolean time = measure == Measure.TIME;
        return new LiveCheck(b, a, b == null || a == null ? Result.WAITING : judge(measure, b, after, a),
                a == null ? 0 : time ? after.executions() : after.requests(), time ? MIN_EXECUTIONS : 1, measure);
    }

    /** An index leaves the number of queries as it is; for a slow statement fewer queries are an effect too. */
    private static Measure measure(ProblemType type, RecommendationKind kind, Load before, Load after) {
        if (kind == RecommendationKind.CREATE_INDEX) {
            return Measure.TIME;
        }
        boolean slow = SLOW_STATEMENT.contains(type) && before != null && before.problemQueryMs() != null;
        return slow && (after == null || !fewerQueries(before, after)) ? Measure.TIME : Measure.QUERIES;
    }

    private static boolean fewerQueries(Load before, Load after) {
        return after.problemQueriesPerRequest() < before.problemQueriesPerRequest() * (1 - QUERIES_TOLERANCE);
    }

    /**
     * Of a held connection (ADR 0098): a shorter hold changes neither the queries nor their time.
     *
     * @param since start of the changed application, null before the change
     */
    static LiveCheck ofHeldConnection(EndpointLoad before, HeldTime heldBefore, Instant since, EndpointLoad after,
                                      HeldTime heldAfter) {
        return new LiveCheck(Load.of(before, heldBefore), since == null ? null : Load.of(after, heldAfter),
                since == null ? Result.WAITING : judge(heldBefore, heldAfter),
                since == null ? 0 : heldAfter.runs(), runsNeeded(heldBefore), Measure.CONNECTION);
    }

    /** A fix that was seen to work, with the numbers of that moment. */
    static LiveCheck worked(ProblemType type, RecommendationKind kind, EndpointLoad before, HeldTime heldBefore,
                            EndpointLoad after, HeldTime heldAfter) {
        Load b = Load.of(before, heldBefore);
        Load a = Load.of(after, heldAfter);
        return new LiveCheck(b, a, Result.WORKS, after.requests(), after.requests(),
                type == ProblemType.HELD_CONNECTION ? Measure.CONNECTION : measure(type, kind, b, a));
    }

    /** The requests are as slow or as many as before the fix, and there are enough of them to say so (ADR 0114). */
    boolean lost() {
        return result == Result.NO_CHANGE && after != null && switch (measure) {
            case QUERIES -> seen >= REQUESTS_OF_LOST_FIX;
            case TIME -> seen >= EXECUTIONS_OF_LOST_FIX;
            case CONNECTION -> true;
        };
    }

    private static long runsNeeded(HeldTime before) {
        double longShare = (double) before.longHolds() / before.runs();
        return longShare == 0 ? MIN_RUNS : Math.max(MIN_RUNS, (long) Math.ceil(EXPECTED_LONG_HOLDS / longShare));
    }

    private static Result judge(HeldTime before, HeldTime after) {
        double longShare = (double) before.longHolds() / before.runs();
        if (after.runs() < runsNeeded(before)) {
            return Result.WAITING;
        }
        // where most runs keep it long, the usual time has to fall; where few do, there have to be half as many
        boolean works = longShare >= 0.5 ? after.medianNs() <= before.medianNs() * (1 - TIME_TOLERANCE)
                : (double) after.longHolds() / after.runs() <= longShare / 2 && after.maxNs() < before.maxNs();
        return works ? Result.WORKS : Result.NO_CHANGE;
    }

    private static Result judge(Measure measure, Load before, EndpointLoad after, Load a) {
        if (measure == Measure.TIME) {
            if (after.executions() < MIN_EXECUTIONS || before.problemQueryMs() == null) {
                return Result.WAITING;
            }
            return a.problemQueryMs() <= before.problemQueryMs() * (1 - TIME_TOLERANCE) ? Result.WORKS
                    : Result.NO_CHANGE;
        }
        return fewerQueries(before, a) ? Result.WORKS : Result.NO_CHANGE;
    }
}
