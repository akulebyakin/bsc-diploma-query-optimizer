package io.github.akulebyakin.qopt.api.problem.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.problem.persistence.ActivityRow;

import org.junit.jupiter.api.Test;

class ActivityWindowTest {

    static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

    @Test
    void twentyFourHoursAreHourlyAndLongerPeriodsDaily() {
        ActivityWindow day = ActivityWindow.of(Duration.ofHours(24), NOW);
        assertThat(day.buckets()).isEqualTo(24);
        assertThat(day.bucketSeconds()).isEqualTo(3600);
        assertThat(day.from()).isEqualTo(NOW.minus(Duration.ofHours(24)));

        ActivityWindow week = ActivityWindow.of(Duration.ofDays(7), NOW);
        assertThat(week.buckets()).isEqualTo(7);
        assertThat(week.bucketSeconds()).isEqualTo(86_400);

        assertThat(ActivityWindow.of(Duration.ofDays(30), NOW).buckets()).isEqualTo(30);
        assertThat(ActivityWindow.of(null, NOW)).isEqualTo(day);
    }

    @Test
    void fillsMissingPartsWithZerosAndDropsRowsOutsideTheWindow() {
        ActivityWindow week = ActivityWindow.of(Duration.ofDays(7), NOW);
        Map<Long, List<Integer>> series = week.series(List.of(new ActivityRow(7, 0, 3), new ActivityRow(7, 6, 5),
                new ActivityRow(7, 7, 99), new ActivityRow(7, -1, 99), new ActivityRow(8, 2, 1)));

        assertThat(week.seriesOf(series, 7)).containsExactly(3, 0, 0, 0, 0, 0, 5);
        assertThat(week.seriesOf(series, 8)).containsExactly(0, 0, 1, 0, 0, 0, 0);
        assertThat(week.seriesOf(series, 9)).containsExactly(0, 0, 0, 0, 0, 0, 0);
    }
}
