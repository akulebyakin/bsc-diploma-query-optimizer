package io.github.akulebyakin.qopt.api.project.service;

import static io.github.akulebyakin.qopt.api.project.service.ConnectionState.IDLE;
import static io.github.akulebyakin.qopt.api.project.service.ConnectionState.LIVE;
import static io.github.akulebyakin.qopt.api.project.service.ConnectionState.REJECTED;
import static io.github.akulebyakin.qopt.api.project.service.ConnectionState.SILENT;
import static io.github.akulebyakin.qopt.api.project.service.ConnectionState.WAITING;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class ConnectionStateTest {

    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

    private static Instant ago(long seconds) {
        return NOW.minusSeconds(seconds);
    }

    @Test
    void nothingYetIsWaiting() {
        assertThat(ConnectionState.of(null, null, null, NOW)).isEqualTo(WAITING);
    }

    @Test
    void statementsInTheLastTwoMinutesAreLive() {
        assertThat(ConnectionState.of(ago(5), ago(5), null, NOW)).isEqualTo(LIVE);
        assertThat(ConnectionState.of(ago(10), ago(120), null, NOW)).isEqualTo(LIVE);
    }

    @Test
    void aRecentHeartbeatWithoutStatementsIsIdle() {
        assertThat(ConnectionState.of(ago(20), ago(900), null, NOW)).isEqualTo(IDLE);
        assertThat(ConnectionState.of(ago(180), null, null, NOW)).isEqualTo(IDLE);
    }

    @Test
    void nothingForMoreThanThreeMinutesIsSilent() {
        assertThat(ConnectionState.of(ago(181), ago(181), null, NOW)).isEqualTo(SILENT);
    }

    @Test
    void onlyRecentRequestsWithTheReplacedKeyAreRejected() {
        assertThat(ConnectionState.of(ago(3600), ago(3600), ago(30), NOW)).isEqualTo(REJECTED);
        assertThat(ConnectionState.of(null, null, ago(30), NOW)).isEqualTo(REJECTED);
        // the new key works again
        assertThat(ConnectionState.of(ago(5), ago(5), ago(30), NOW)).isEqualTo(LIVE);
        // too long ago
        assertThat(ConnectionState.of(ago(3600), ago(3600), ago(601), NOW)).isEqualTo(SILENT);
    }
}
