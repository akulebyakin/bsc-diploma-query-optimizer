package io.github.akulebyakin.qopt.api.project.service;

import java.time.Duration;
import java.time.Instant;

/**
 * Connection state of a project's collector (ADR 0058), derived from the times in {@code collector_contact}. The
 * collector sends statements within seconds and an empty batch (heartbeat) after 60 seconds without one.
 */
public enum ConnectionState {
    /** Nothing ever arrived. */
    WAITING,
    /** Statements in the last {@link #LIVE_WINDOW}. */
    LIVE,
    /** No statements lately, but the collector was heard within {@link #IDLE_WINDOW}: the application runs. */
    IDLE,
    /** Data arrived before, but nothing for longer than {@link #IDLE_WINDOW}: stopped or cut off. */
    SILENT,
    /** Only requests with the replaced key since the last accepted batch, the last within {@link #REJECTED_WINDOW}. */
    REJECTED;

    static final Duration LIVE_WINDOW = Duration.ofMinutes(2);
    static final Duration IDLE_WINDOW = Duration.ofMinutes(3);
    static final Duration REJECTED_WINDOW = Duration.ofMinutes(10);

    /**
     * @param lastSeenAt     last accepted batch, heartbeats included; null if none
     * @param lastDataAt     last accepted batch with statements; null if none
     * @param lastRejectedAt last request with the replaced key; null if none
     */
    public static ConnectionState of(Instant lastSeenAt, Instant lastDataAt, Instant lastRejectedAt, Instant now) {
        if (lastRejectedAt != null && lastRejectedAt.isAfter(now.minus(REJECTED_WINDOW))
                && (lastSeenAt == null || lastRejectedAt.isAfter(lastSeenAt))) {
            return REJECTED;
        }
        if (lastSeenAt == null) {
            return WAITING;
        }
        if (lastDataAt != null && !lastDataAt.isBefore(now.minus(LIVE_WINDOW))) {
            return LIVE;
        }
        return lastSeenAt.isBefore(now.minus(IDLE_WINDOW)) ? SILENT : IDLE;
    }
}
