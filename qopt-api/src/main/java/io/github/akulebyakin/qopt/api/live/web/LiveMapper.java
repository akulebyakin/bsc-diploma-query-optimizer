package io.github.akulebyakin.qopt.api.live.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import io.github.akulebyakin.qopt.api.live.service.LiveSnapshot;
import io.github.akulebyakin.qopt.api.live.web.dto.LiveIngest;

/** {@link LiveSnapshot} to the schema {@code LiveIngest}. */
final class LiveMapper {

    private LiveMapper() {
    }

    static LiveIngest toDto(LiveSnapshot s) {
        return new LiveIngest(s.projectId(), utc(s.generatedAt()), s.totalStatements(), s.totalBatches(),
                s.endpoints(), utc(s.lastReceivedAt()), s.lastBatchId(), window(s.lastMinute()),
                window(s.lastFiveMinutes()));
    }

    private static LiveIngest.Window window(LiveSnapshot.WindowCounts w) {
        return new LiveIngest.Window(w.seconds(), w.batches(), w.statements(),
                Math.round(w.statementsPerSecond() * 100) / 100.0);
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
