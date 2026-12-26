package io.github.akulebyakin.qopt.api.fixplan.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.fixplan.persistence.EndpointLoad;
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
        return LiveCheck.of(kind, BEFORE, CHANGED, after).result();
    }

    @Test
    void waitsBeforeTheChangeAndForTheFirstRequest() {
        assertThat(LiveCheck.of(RecommendationKind.N_PLUS_ONE_FIX, BEFORE, null, EndpointLoad.NONE))
                .satisfies(c -> assertThat(c.after()).isNull())
                .satisfies(c -> assertThat(c.before().queriesPerRequest()).isEqualTo(22))
                .satisfies(c -> assertThat(c.result()).isEqualTo(Result.WAITING));
        assertThat(result(RecommendationKind.N_PLUS_ONE_FIX, EndpointLoad.NONE)).isEqualTo(Result.WAITING);
        assertThat(LiveCheck.of(RecommendationKind.N_PLUS_ONE_FIX, EndpointLoad.NONE, CHANGED, BEFORE).result())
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

    @Test
    void aHeldConnectionAndAProblemWithoutAnEndpointAreNotMeasured() {
        assertThat(FixPlanService.measurable(ProblemType.N_PLUS_ONE, 1L, 2L)).isTrue();
        assertThat(FixPlanService.measurable(ProblemType.HELD_CONNECTION, 1L, 2L))
                .as("a shorter hold keeps every query as it is").isFalse();
        assertThat(FixPlanService.measurable(ProblemType.N_PLUS_ONE, null, null)).isFalse();
    }
}
