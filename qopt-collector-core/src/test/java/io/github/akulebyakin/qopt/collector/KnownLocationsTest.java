package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class KnownLocationsTest {

    private static final String ENDPOINT = "GET /owners/{ownerId}";
    private static final String SQL = "select * from owners where id = ?";
    private static final CodeLocation FIRST = new CodeLocation("app.OwnerController", "show", 10);
    private static final CodeLocation SECOND = new CodeLocation("app.OwnerController", "show", 20);

    private long now;
    private long step = KnownLocations.CHECK_PAUSE_NANOS;
    private final KnownLocations known = new KnownLocations(() -> now += step);
    private int walks;

    private Supplier<CodeLocation> at(CodeLocation place) {
        return () -> {
            walks++;
            return place;
        };
    }

    private void execute(int times, CodeLocation place) {
        for (int i = 0; i < times; i++) {
            known.locate(ENDPOINT, SQL, null, at(place));
        }
    }

    @Test
    void walksTheStackRarelyOnceThePlaceIsKnown() {
        step = KnownLocations.LONG_PAUSE_NANOS;
        execute(KnownLocations.LEARNED, FIRST);
        assertThat(walks).isEqualTo(KnownLocations.LEARNED);

        for (int i = 0; i < 16_000; i++) {
            assertThat(known.locate(ENDPOINT, SQL, null, at(FIRST)).location()).isEqualTo(FIRST);
        }

        // 1,000 expected; the bounds are about ten standard deviations away
        assertThat(walks - KnownLocations.LEARNED).isBetween(700, 1_300);
    }

    @Test
    void walksAtMostOnceASecondOnceThePlaceIsKnown() {
        step = KnownLocations.CHECK_PAUSE_NANOS / 1_000;
        execute(100_000, FIRST);

        // about 6,250 of the executions ask the clock, which moves on by a millisecond each time
        assertThat(walks - KnownLocations.LEARNED).isBetween(4, 8);
    }

    @Test
    void walksOnceInTenSecondsWhenThePlaceIsSettled() {
        execute(5_000, FIRST);
        assertThat(walks).isGreaterThan(KnownLocations.LEARNED + KnownLocations.SETTLED);
        walks = 0;
        step = KnownLocations.LONG_PAUSE_NANOS / 1_000;

        execute(100_000, FIRST);

        assertThat(walks).isBetween(4, 8);
    }

    @Test
    void walksTheStackEveryTimeOnceASecondPlaceIsSeen() {
        execute(1, FIRST);
        execute(1, SECOND);
        walks = 0;

        for (int i = 0; i < 200; i++) {
            CodeLocation place = i % 2 == 0 ? FIRST : SECOND;
            assertThat(known.locate(ENDPOINT, SQL, null, at(place)).location()).isEqualTo(place);
        }

        assertThat(walks).isEqualTo(200);
    }

    @Test
    void noticesASecondPlaceThatAppearsLater() {
        execute(100, FIRST);

        int wrong = 0;
        for (int i = 0; i < 2_000; i++) {
            wrong += known.locate(ENDPOINT, SQL, null, at(SECOND)).location().equals(FIRST) ? 1 : 0;
        }

        // 16 expected; more than 300 has a probability of about 1 in 200 million
        assertThat(wrong).isLessThan(300);
    }

    @Test
    void keepsEndpointsAndStatementsApart() {
        execute(100, FIRST);

        assertThat(known.locate("GET /vets", SQL, null, at(SECOND)).location()).isEqualTo(SECOND);
        assertThat(known.locate(ENDPOINT, SQL + " limit 1", null, at(SECOND)).location()).isEqualTo(SECOND);
    }

    @Test
    void tellsTwoPlacesApartByTheStatementBefore() {
        KnownLocations.Step before = new KnownLocations.Step("select * from pets", FIRST);
        for (int i = 0; i < 1_000; i++) {
            assertThat(known.locate(ENDPOINT, SQL, null, at(FIRST)).location()).isEqualTo(FIRST);
            assertThat(known.locate(ENDPOINT, SQL, before, at(SECOND)).location()).isEqualTo(SECOND);
        }

        assertThat(walks).isLessThan(500);
    }

    @Test
    void remembersThatThereIsNoPlace() {
        execute(100, null);

        assertThat(known.locate(ENDPOINT, SQL, null, at(null)).location()).isNull();
        assertThat(walks).isLessThan(100);
    }

    @Test
    void isBounded() {
        for (int i = 0; i < KnownLocations.MAX_ENTRIES + 10; i++) {
            assertThat(known.locate(ENDPOINT, SQL + i, null, at(FIRST)).location()).isEqualTo(FIRST);
        }
        known.locate(ENDPOINT, "x".repeat(KnownLocations.MAX_LENGTH + 1), null, at(FIRST));

        assertThat(known.size()).isEqualTo(KnownLocations.MAX_ENTRIES);
    }
}
