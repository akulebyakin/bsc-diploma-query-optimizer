package io.github.akulebyakin.qopt.api.live.service;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/** Periods of the Live page with the step of their series. */
public enum AnalyticsPeriod {

    FIVE_MINUTES("5m", Duration.ofMinutes(5), Duration.ofSeconds(30)),
    HOUR("1h", Duration.ofHours(1), Duration.ofMinutes(5)),
    DAY("24h", Duration.ofHours(24), Duration.ofHours(1)),
    WEEK("7d", Duration.ofDays(7), Duration.ofHours(6)),
    /** Since the first request; the step depends on how long ago that was. */
    ALL("all", null, null);

    /** Values of the contract. */
    public static final List<String> CODES = Arrays.stream(values()).map(AnalyticsPeriod::code).toList();

    private final String code;
    private final Duration length;
    private final Duration step;

    AnalyticsPeriod(String code, Duration length, Duration step) {
        this.code = code;
        this.length = length;
        this.step = step;
    }

    public String code() {
        return code;
    }

    Duration length() {
        return length;
    }

    Duration step() {
        return step;
    }

    /** The period of a contract value, which the caller has checked against {@link #CODES}. */
    public static AnalyticsPeriod of(String code) {
        return Arrays.stream(values()).filter(p -> p.code.equals(code)).findFirst().orElseThrow();
    }
}
