package io.github.akulebyakin.qopt.api.fixplan.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.fixplan.persistence.EndpointLoad;
import io.github.akulebyakin.qopt.api.fixplan.persistence.HeldTime;
import io.github.akulebyakin.qopt.api.fixplan.service.LiveCheck.Measure;
import io.github.akulebyakin.qopt.api.fixplan.service.LiveCheck.Result;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;

import org.junit.jupiter.api.Test;

class LiveCheckTest {

    static final Instant CHANGED = Instant.parse("2026-12-26T10:00:00Z");
    static final long MS = 1_000_000;
    /** 10 requests with 22 queries each, 20 of them the problem's, 2 ms per query. */
    static final EndpointLoad BEFORE = new EndpointLoad(10, 220, 200, 400 * MS);

    static Result result(RecommendationKind kind, EndpointLoad after) {
        return LiveCheck.of(ProblemType.N_PLUS_ONE, kind, BEFORE, CHANGED, after).result();
    }

    @Test
    void waitsBeforeTheChangeAndForTheFirstRequest() {
        assertThat(LiveCheck.of(ProblemType.N_PLUS_ONE, RecommendationKind.N_PLUS_ONE_FIX, BEFORE, null, EndpointLoad.NONE))
                .satisfies(c -> assertThat(c.after()).isNull())
                .satisfies(c -> assertThat(c.before().queriesPerRequest()).isEqualTo(22))
                .satisfies(c -> assertThat(c.result()).isEqualTo(Result.WAITING));
        assertThat(result(RecommendationKind.N_PLUS_ONE_FIX, EndpointLoad.NONE)).isEqualTo(Result.WAITING);
        assertThat(LiveCheck.of(ProblemType.N_PLUS_ONE, RecommendationKind.N_PLUS_ONE_FIX, EndpointLoad.NONE, CHANGED, BEFORE).result())
                .isEqualTo(Result.WAITING);
    }

    @Test
    void fewerQueriesPerRequestProveAChangeOfTheQueries() {
        assertThat(result(RecommendationKind.N_PLUS_ONE_FIX, new EndpointLoad(1, 2, 0, 0))).isEqualTo(Result.WORKS);
        assertThat(result(RecommendationKind.BATCH_WRITE, new EndpointLoad(2, 6, 2, MS))).isEqualTo(Result.WORKS);
        // twice the requests with the same queries in each is no effect
        assertThat(result(RecommendationKind.QUERY_REWRITE, new EndpointLoad(20, 440, 400, 1))).isEqualTo(Result.NO_CHANGE);
        assertThat(result(RecommendationKind.N_PLUS_ONE_FIX, new EndpointLoad(10, 205, 185, 1)))
                .as("less than 10 %").isEqualTo(Result.NO_CHANGE);
    }

    @Test
    void aFasterQueryProvesAnIndexAfterEnoughExecutions() {
        assertThat(result(RecommendationKind.CREATE_INDEX, new EndpointLoad(4, 4, 4, 4))).isEqualTo(Result.WAITING);
        assertThat(result(RecommendationKind.CREATE_INDEX, new EndpointLoad(5, 5, 5, 5 * MS))).isEqualTo(Result.WORKS);
        assertThat(result(RecommendationKind.CREATE_INDEX, new EndpointLoad(5, 5, 5, 9 * MS)))
                .as("10 % faster is within the noise").isEqualTo(Result.NO_CHANGE);
    }

    /** An index made by hand: as many queries as before, each one faster (ADR 0111). */
    @Test
    void aSlowQueryWithoutASuggestionIsJudgedByItsTimeToo() {
        EndpointLoad once = new EndpointLoad(10, 10, 10, 100 * MS);
        assertThat(slow(once, null, EndpointLoad.NONE))
                .satisfies(c -> assertThat(c.result()).isEqualTo(Result.WAITING))
                .satisfies(c -> assertThat(c.needed()).isEqualTo(5));
        assertThat(slow(once, CHANGED, new EndpointLoad(2, 2, 2, 2 * MS)).result()).isEqualTo(Result.WAITING);
        assertThat(slow(once, CHANGED, new EndpointLoad(5, 5, 5, 5 * MS)))
                .satisfies(c -> assertThat(c.result()).isEqualTo(Result.WORKS))
                .satisfies(c -> assertThat(c.measure()).isEqualTo(Measure.TIME));
        assertThat(slow(once, CHANGED, new EndpointLoad(5, 5, 5, 50 * MS)).result()).isEqualTo(Result.NO_CHANGE);
        assertThat(slow(once, CHANGED, new EndpointLoad(1, 1, 0, 0))).as("pagination makes it another query")
                .satisfies(c -> assertThat(c.result()).isEqualTo(Result.WORKS))
                .satisfies(c -> assertThat(c.measure()).isEqualTo(Measure.QUERIES));
    }

    private static LiveCheck slow(EndpointLoad before, Instant since, EndpointLoad after) {
        return LiveCheck.of(ProblemType.FULL_SCAN, null, before, since, after);
    }

    @Test
    void saysHowManyRequestsItStillNeeds() {
        LiveCheck index = LiveCheck.of(ProblemType.N_PLUS_ONE, RecommendationKind.CREATE_INDEX, BEFORE, CHANGED, new EndpointLoad(3, 3, 3, 3));
        assertThat(index.seen()).isEqualTo(3);
        assertThat(index.needed()).isEqualTo(5);
        LiveCheck rare = LiveCheck.ofHeldConnection(BEFORE, new HeldTime(100, 5, 0, 6_000 * MS), CHANGED, BEFORE,
                new HeldTime(59, 0, 0, 0));
        assertThat(rare.seen()).isEqualTo(59);
        assertThat(rare.needed()).isEqualTo(60);
    }

    /** ADR 0114: the first requests after a start are cold, so a few slow ones do not take a fix back. */
    @Test
    void aFixIsLostOnlyAfterEnoughRequestsWithoutItsEffect() {
        assertThat(lost(RecommendationKind.BATCH_WRITE, new EndpointLoad(2, 44, 40, MS))).isFalse();
        assertThat(lost(RecommendationKind.BATCH_WRITE, new EndpointLoad(3, 66, 60, MS))).isTrue();
        assertThat(lost(RecommendationKind.BATCH_WRITE, new EndpointLoad(3, 9, 3, MS))).isFalse();
        assertThat(lost(RecommendationKind.CREATE_INDEX, new EndpointLoad(19, 19, 19, 38 * MS))).isFalse();
        assertThat(lost(RecommendationKind.CREATE_INDEX, new EndpointLoad(20, 20, 20, 40 * MS))).isTrue();
        assertThat(lost(RecommendationKind.CREATE_INDEX, new EndpointLoad(20, 20, 20, 20 * MS))).isFalse();
        assertThat(lost(RecommendationKind.BATCH_WRITE, EndpointLoad.NONE)).isFalse();
    }

    private static boolean lost(RecommendationKind kind, EndpointLoad now) {
        return LiveCheck.of(ProblemType.N_PLUS_ONE, kind, BEFORE, CHANGED, now).lost();
    }

    static Result held(HeldTime before, HeldTime after) {
        return LiveCheck.ofHeldConnection(BEFORE, before, CHANGED, BEFORE, after).result();
    }

    @Test
    void aShorterHoldProvesTheFixOfAHeldConnection() {
        HeldTime usual = new HeldTime(10, 8, 4_000 * MS, 9_000 * MS);
        assertThat(LiveCheck.ofHeldConnection(BEFORE, usual, null, EndpointLoad.NONE, null).result())
                .isEqualTo(Result.WAITING);
        assertThat(held(usual, new HeldTime(4, 0, 0, 0))).as("too few runs").isEqualTo(Result.WAITING);
        assertThat(held(usual, new HeldTime(5, 0, 0, 0))).as("below 0.1 s is a result").isEqualTo(Result.WORKS);
        assertThat(held(usual, new HeldTime(5, 5, 3_900 * MS, 4_000 * MS))).isEqualTo(Result.NO_CHANGE);
        assertThat(LiveCheck.ofHeldConnection(BEFORE, usual, CHANGED, BEFORE, new HeldTime(5, 0, 0, 200 * MS)).after())
                .satisfies(l -> assertThat(l.heldMedianMs()).isZero())
                .satisfies(l -> assertThat(l.heldMaxMs()).isEqualTo(200));
    }

    /** A median says nothing where only some runs wait, and a few quick runs after the change prove nothing. */
    @Test
    void rareLongHoldsNeedEnoughRunsAndHaveToBecomeRarer() {
        HeldTime rare = new HeldTime(100, 5, 0, 6_000 * MS);
        assertThat(held(rare, new HeldTime(59, 0, 0, 0))).isEqualTo(Result.WAITING);
        assertThat(held(rare, new HeldTime(60, 0, 0, 0))).isEqualTo(Result.WORKS);
        assertThat(held(rare, new HeldTime(60, 3, 0, 5_000 * MS))).isEqualTo(Result.NO_CHANGE);
    }
}
