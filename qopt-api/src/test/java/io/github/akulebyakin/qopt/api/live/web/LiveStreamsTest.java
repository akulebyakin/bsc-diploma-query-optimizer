package io.github.akulebyakin.qopt.api.live.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import io.github.akulebyakin.qopt.api.live.service.LiveFanOut;
import io.github.akulebyakin.qopt.api.live.service.LiveIngestService;
import io.github.akulebyakin.qopt.api.live.service.LiveMetrics;
import io.github.akulebyakin.qopt.api.live.service.LiveProperties;
import io.github.akulebyakin.qopt.api.live.service.LiveSnapshot;
import io.github.akulebyakin.qopt.api.live.service.LiveSnapshot.WindowCounts;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** A replica that stops lets its streams go at once: an open one would hold the graceful shutdown for 30 s. */
class LiveStreamsTest {

    static final Instant NOW = Instant.parse("2026-12-27T12:00:00Z");
    static final long PROJECT = 7;

    final LiveIngestService live = mock();
    final LiveStreams streams = new LiveStreams(live, mock(LiveFanOut.class), mock(LiveMetrics.class),
            new LiveProperties(true, Duration.ofHours(1), Duration.ofHours(2)), Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void aSnapshotOfTheProject() {
        when(live.snapshot(PROJECT)).thenReturn(new LiveSnapshot(PROJECT, NOW, 0, 0, 0, null, null,
                new WindowCounts(60, 0, 0), new WindowCounts(300, 0, 0), List.of(), 0L));
    }

    @Test
    void aStoppingReplicaEndsItsStreams() {
        SseEmitter open = streams.open(PROJECT);
        assertThat(streams.openStreams()).isEqualTo(1);

        streams.close();

        assertThat(streams.openStreams()).isZero();
        assertEnded(open);
    }

    @Test
    void aStoppingReplicaKeepsNoNewStream() {
        streams.close();

        SseEmitter late = streams.open(PROJECT);

        assertThat(streams.openStreams()).isZero();
        assertEnded(late);
    }

    private static void assertEnded(SseEmitter emitter) {
        assertThatThrownBy(() -> emitter.send("more")).isInstanceOf(IllegalStateException.class);
    }
}
