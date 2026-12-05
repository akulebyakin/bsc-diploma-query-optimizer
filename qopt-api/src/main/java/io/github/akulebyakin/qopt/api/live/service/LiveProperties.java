package io.github.akulebyakin.qopt.api.live.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the live ingest telemetry ({@code qopt.live.*}, {@code docs/realtime/README.md}).
 *
 * @param enabled        false = no Kafka listener and no Redis subscription; the snapshot and the stream still
 *                       answer, with figures read when asked
 * @param refreshInterval how often an open stream gets a fresh snapshot without a new batch, so that the windows
 *                       slide and an idle proxy does not close the connection
 * @param streamLifetime how long one stream stays open; then the server asks the client to reconnect, which checks
 *                       the session and the role again
 */
@ConfigurationProperties("qopt.live")
public record LiveProperties(@DefaultValue("true") boolean enabled,
        @DefaultValue("15s") Duration refreshInterval,
        @DefaultValue("15m") Duration streamLifetime) {

    public LiveProperties {
        if (refreshInterval.isNegative() || refreshInterval.isZero() || streamLifetime.compareTo(refreshInterval) < 0) {
            throw new IllegalArgumentException(
                    "qopt.live.refresh-interval must be positive and not longer than qopt.live.stream-lifetime");
        }
    }
}
