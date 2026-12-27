package io.github.akulebyakin.qopt.api.live.web;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import io.github.akulebyakin.qopt.api.live.service.LiveFanOut;
import io.github.akulebyakin.qopt.api.live.service.LiveIngestService;
import io.github.akulebyakin.qopt.api.live.service.LiveMetrics;
import io.github.akulebyakin.qopt.api.live.service.LiveProperties;
import io.github.akulebyakin.qopt.api.live.service.LiveSnapshot;

import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Open Server-Sent Events streams of this replica, per project. Events (all with a {@code LiveIngest} JSON as
 * {@code data}):
 * <ul>
 *   <li>{@value #SNAPSHOT}: at once when the stream opens, then every {@code qopt.live.refresh-interval}, so the
 *       windows slide without new batches and idle proxies keep the connection;</li>
 *   <li>{@value #BATCH}: a stored batch changed the figures (from {@link LiveFanOut}, on whichever replica handled
 *       the Kafka record);</li>
 *   <li>{@value #RECONNECT}: the stream reached {@code qopt.live.stream-lifetime} and is closed; the client opens a
 *       new one, which checks the session and the role again.</li>
 * </ul>
 * Each event carries an {@code id} (the snapshot time in epoch milliseconds) for logging; the server does not replay
 * missed events, because the next snapshot carries the full state.
 */
@Component
public class LiveStreams {

    static final String SNAPSHOT = "snapshot";
    static final String BATCH = "batch";
    static final String RECONNECT = "reconnect";

    private final LiveIngestService live;
    private final LiveMetrics metrics;
    private final LiveProperties properties;
    private final Clock clock;
    private final Map<Long, Set<Stream>> streams = new ConcurrentHashMap<>();
    private final ScheduledExecutorService refresher;
    private volatile boolean closing;

    public LiveStreams(LiveIngestService live, LiveFanOut fanOut, LiveMetrics metrics, LiveProperties properties,
            Clock clock) {
        this.live = live;
        this.metrics = metrics;
        this.properties = properties;
        this.clock = clock;
        fanOut.receiveWith((projectId, snapshot) -> send(projectId, BATCH, snapshot));
        metrics.streams(this::openStreams);
        this.refresher = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon()
                .name("qopt-live-refresh").factory());
        long period = properties.refreshInterval().toMillis();
        refresher.scheduleWithFixedDelay(this::refreshAll, period, period, TimeUnit.MILLISECONDS);
    }

    /**
     * Opens a stream of a project with its first snapshot; the caller has checked the role.
     *
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    SseEmitter open(long projectId) {
        LiveSnapshot first = live.snapshot(projectId);
        // a safety limit only: the refresh closes the stream with "reconnect" when its lifetime is over
        SseEmitter emitter = new SseEmitter(properties.streamLifetime().plus(properties.refreshInterval())
                .multipliedBy(2).toMillis());
        Stream stream = new Stream(emitter, clock.instant());
        emitter.onCompletion(() -> remove(projectId, stream));
        emitter.onTimeout(() -> remove(projectId, stream));
        emitter.onError(error -> remove(projectId, stream));
        streams.computeIfAbsent(projectId, id -> ConcurrentHashMap.newKeySet()).add(stream);
        if (!stream.send(SNAPSHOT, first)) {
            remove(projectId, stream);
        }
        if (closing) { // without "reconnect": the client waits a second and then finds another replica
            emitter.complete();
            remove(projectId, stream);
        }
        return emitter;
    }

    int openStreams() {
        return streams.values().stream().mapToInt(Set::size).sum();
    }

    /** Sends a fresh snapshot to every open stream; ends the streams whose lifetime is over. */
    void refreshAll() {
        Instant now = clock.instant();
        for (Map.Entry<Long, Set<Stream>> entry : streams.entrySet()) {
            long projectId = entry.getKey();
            for (Stream stream : Set.copyOf(entry.getValue())) {
                if (!stream.openedAt().plus(properties.streamLifetime()).isAfter(now)) {
                    stream.reconnect();
                    remove(projectId, stream);
                }
            }
            if (entry.getValue().isEmpty()) {
                continue;
            }
            try {
                send(projectId, SNAPSHOT, live.snapshot(projectId));
            } catch (RuntimeException e) {
                metrics.refreshFailed(projectId, e);
            }
        }
    }

    private void send(long projectId, String name, LiveSnapshot snapshot) {
        Set<Stream> open = streams.get(projectId);
        if (open == null) {
            return;
        }
        for (Stream stream : Set.copyOf(open)) {
            if (!stream.send(name, snapshot)) {
                remove(projectId, stream);
            }
        }
    }

    private void remove(long projectId, Stream stream) {
        streams.computeIfPresent(projectId, (id, set) -> {
            set.remove(stream);
            return set.isEmpty() ? null : set;
        });
    }

    /**
     * Ends the streams of this replica as soon as it starts to stop, so that the clients move to another one. An open
     * stream is an active request: the graceful shutdown of the web server would wait for it until its time limit
     * (30 s), while the stream gets no more events.
     */
    @EventListener(ContextClosedEvent.class)
    void close() {
        closing = true;
        refresher.shutdownNow();
        streams.values().forEach(set -> set.forEach(Stream::reconnect));
        streams.clear();
    }

    /** One open stream. */
    private record Stream(SseEmitter emitter, Instant openedAt) {

        /** False when the client is gone; the emitter is then completed. */
        boolean send(String name, LiveSnapshot snapshot) {
            try {
                emitter.send(SseEmitter.event().name(name).id(Long.toString(snapshot.generatedAt().toEpochMilli()))
                        .data(LiveMapper.toDto(snapshot), MediaType.APPLICATION_JSON));
                return true;
            } catch (IOException | IllegalStateException e) {
                emitter.completeWithError(e);
                return false;
            }
        }

        void reconnect() {
            try {
                emitter.send(SseEmitter.event().name(RECONNECT).data("{}", MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                // the client is already gone
            }
            emitter.complete();
        }
    }
}
