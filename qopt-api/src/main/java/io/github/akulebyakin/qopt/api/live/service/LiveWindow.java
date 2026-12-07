package io.github.akulebyakin.qopt.api.live.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import io.github.akulebyakin.qopt.api.config.CacheConfig;
import io.github.akulebyakin.qopt.api.live.persistence.LiveIngestReads;
import io.github.akulebyakin.qopt.api.live.persistence.LiveIngestReads.BatchRow;
import io.github.akulebyakin.qopt.api.live.service.LiveSnapshot.WindowCounts;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.stereotype.Component;

/**
 * Sliding windows of received batches per project in Redis: a sorted set {@code qopt:api:live:window:<projectId>}
 * with one member {@code <batchId>:<statements>} per batch, scored by the time the ingest service stored it (epoch
 * milliseconds). Members older than {@link #RETAINED} are removed on every write; the key expires when no batch
 * arrives. The member is the batch id, so a redelivered Kafka record adds nothing. Shared by every {@code qopt-api}
 * replica.
 *
 * <p>Redis holds no data of its own: an empty or lost window is seeded from {@code ingest_batch} (the source of
 * truth, ADR 0018) the next time it is read or written.
 */
@Component
public class LiveWindow {

    /** Longest window served (five minutes); older members are removed. */
    static final Duration RETAINED = Duration.ofMinutes(5);
    static final Duration SHORT = Duration.ofMinutes(1);
    /** The key outlives the newest member a little, so that an idle project's window disappears. */
    static final Duration KEY_TTL = RETAINED.plusMinutes(1);
    static final String KEY_PREFIX = CacheConfig.KEY_PREFIX + "live:window:";

    private final StringRedisTemplate redis;
    private final LiveIngestReads reads;

    public LiveWindow(StringRedisTemplate redis, LiveIngestReads reads) {
        this.redis = redis;
        this.reads = reads;
    }

    static String key(long projectId) {
        return KEY_PREFIX + projectId;
    }

    /** Adds a stored batch to the project's window. */
    public void record(long projectId, BatchRow batch, Instant now) {
        seedIfMissing(projectId, now);
        add(projectId, List.of(batch), now);
    }

    /** Windows of one and five minutes that end at {@code now}, and the newest batch id in them. */
    public Counts counts(long projectId, Instant now) {
        seedIfMissing(projectId, now);
        Set<TypedTuple<String>> members = redis.opsForZSet().rangeByScoreWithScores(key(projectId),
                now.minus(RETAINED).toEpochMilli(), Double.POSITIVE_INFINITY);
        List<BatchRow> batches = new ArrayList<>();
        for (TypedTuple<String> member : members == null ? Set.<TypedTuple<String>>of() : members) {
            Member parsed = Member.parse(member.getValue());
            Double score = member.getScore();
            long millis = score == null ? 0 : score.longValue();
            batches.add(new BatchRow(parsed.batchId(), Instant.ofEpochMilli(millis), parsed.statements()));
        }
        return countsOf(batches, now);
    }

    /**
     * Windows of one and five minutes that end at {@code now} over the given batches; batches outside the longer
     * window are ignored. Also used without Redis ({@code LiveIngestService} falls back to the database).
     */
    public static Counts countsOf(List<BatchRow> batches, Instant now) {
        Instant longFrom = now.minus(RETAINED);
        Instant shortFrom = now.minus(SHORT);
        long batches5 = 0;
        long statements5 = 0;
        long batches1 = 0;
        long statements1 = 0;
        BatchRow newest = null;
        for (BatchRow batch : batches) {
            if (batch.receivedAt().isBefore(longFrom)) {
                continue;
            }
            batches5++;
            statements5 += batch.statements();
            if (!batch.receivedAt().isBefore(shortFrom)) {
                batches1++;
                statements1 += batch.statements();
            }
            if (newest == null || batch.receivedAt().isAfter(newest.receivedAt())
                    || batch.receivedAt().equals(newest.receivedAt()) && batch.id() > newest.id()) {
                newest = batch;
            }
        }
        return new Counts(new WindowCounts(SHORT.toSeconds(), batches1, statements1),
                new WindowCounts(RETAINED.toSeconds(), batches5, statements5), newest == null ? null : newest.id());
    }

    private void seedIfMissing(long projectId, Instant now) {
        if (Boolean.TRUE.equals(redis.hasKey(key(projectId)))) {
            return;
        }
        List<BatchRow> recent = reads.receivedSince(projectId, now.minus(RETAINED));
        if (!recent.isEmpty()) {
            add(projectId, recent, now);
        }
    }

    private void add(long projectId, List<BatchRow> batches, Instant now) {
        String key = key(projectId);
        for (BatchRow batch : batches) {
            redis.opsForZSet().add(key, new Member(batch.id(), batch.statements()).toString(),
                    batch.receivedAt().toEpochMilli());
        }
        redis.opsForZSet().removeRangeByScore(key, Double.NEGATIVE_INFINITY,
                now.minus(RETAINED).toEpochMilli() - 1);
        redis.expire(key, KEY_TTL);
    }

    /** The two windows and the newest batch id seen in the longer one ({@code null} when empty). */
    public record Counts(WindowCounts lastMinute, WindowCounts lastFiveMinutes, Long newestBatchId) {
    }

    /** One sorted-set member: {@code <batchId>:<statements>}. */
    record Member(long batchId, int statements) {

        static Member parse(String value) {
            if (value == null) {
                throw new IllegalStateException("unexpected member of a live window");
            }
            int colon = value.indexOf(':');
            if (colon <= 0) {
                throw new IllegalStateException("unexpected member of a live window");
            }
            return new Member(Long.parseLong(value.substring(0, colon)),
                    Integer.parseInt(value.substring(colon + 1)));
        }

        @Override
        public String toString() {
            return batchId + ":" + statements;
        }
    }
}
