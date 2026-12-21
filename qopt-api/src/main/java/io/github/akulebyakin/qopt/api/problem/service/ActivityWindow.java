package io.github.akulebyakin.qopt.api.problem.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.problem.persistence.ActivityRow;

/**
 * The window of the activity charts (ADR 0062): the period before now in equal parts, hours for 24 hours and days
 * for longer periods, so the problem list's sparklines and their sum have 24, 7 or 30 points.
 *
 * @param from          start of the first part
 * @param bucketSeconds length of one part
 * @param buckets       number of parts
 */
record ActivityWindow(Instant from, long bucketSeconds, int buckets) {

    static final Duration DEFAULT_PERIOD = Duration.ofHours(24);

    /** The window of {@code period} (24 hours when null) that ends at {@code now}. */
    static ActivityWindow of(Duration period, Instant now) {
        Duration length = period == null ? DEFAULT_PERIOD : period;
        Duration part = length.compareTo(DEFAULT_PERIOD) <= 0 ? Duration.ofHours(1) : Duration.ofDays(1);
        int buckets = Math.toIntExact(length.dividedBy(part));
        return new ActivityWindow(now.minus(part.multipliedBy(buckets)), part.toSeconds(), buckets);
    }

    /** Counts per problem, with a zero for every part without an execution. */
    Map<Long, List<Integer>> series(List<ActivityRow> rows) {
        Map<Long, List<Integer>> series = new HashMap<>();
        for (ActivityRow row : rows) {
            if (row.bucket() < 0 || row.bucket() >= buckets) {
                continue;
            }
            series.computeIfAbsent(row.problemId(), id -> new ArrayList<>(Collections.nCopies(buckets, 0)))
                    .set(row.bucket(), Math.toIntExact(Math.min(row.statements(), Integer.MAX_VALUE)));
        }
        return series;
    }

    /** The series of one problem; all zeros when nothing ran. */
    List<Integer> seriesOf(Map<Long, List<Integer>> series, long problemId) {
        return series.getOrDefault(problemId, Collections.nCopies(buckets, 0));
    }
}
