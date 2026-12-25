package io.github.akulebyakin.qopt.replay;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.replay.measure.Measurement;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.measure.RunRecord;
import io.github.akulebyakin.qopt.replay.measure.RunSample;
import io.github.akulebyakin.qopt.replay.measure.Variant;

import java.util.List;

import org.junit.jupiter.api.Test;

/** DEF-46 (#385): a long way to the database hides a part of the speedup, so the result says it. */
class RoundTripNoteTest {

    /** 100 statements per run: 1.7 ms each before, 0.5 ms each after. */
    private static final Measurement MEASUREMENT = new Measurement(List.of(
            new RunRecord(0, Variant.BEFORE, RunRecord.Phase.MEASURED, 100, new RunSample(170_000_000, 100, 0, 0)),
            new RunRecord(1, Variant.AFTER, RunRecord.Phase.MEASURED, 100, new RunSample(50_000_000, 100, 0, 0))),
            100, 500_000, List.of(Variant.BEFORE, Variant.AFTER), MeasurementConfig.defaults(), List.of());

    @Test
    void aLargeRoundTripIsNoted() {
        assertThat(Verifier.roundTripNote(MEASUREMENT, 400_000)).get().asString()
                .contains("an empty query takes 0.40 ms, a measured one 0.50 ms");
    }

    @Test
    void aSmallRoundTripIsNot() {
        assertThat(Verifier.roundTripNote(MEASUREMENT, 50_000)).isEmpty();
    }
}
