package io.github.akulebyakin.qopt.api.verification.service;

import java.time.Duration;
import java.util.Optional;

/**
 * Periods of recorded executions that a verification can replay (SCR-07). The workload ID of the contract is
 * {@code <endpoint>|<code>}, e.g. {@code GET /owners|24h}; the worker replays the suggestion's statement with the
 * parameter shapes recorded for it in this period before the start (ADR 0084).
 */
public enum WorkloadPeriod {

    LAST_24_HOURS("24h", "last 24 hours", Duration.ofDays(1)),
    LAST_7_DAYS("7d", "last 7 days", Duration.ofDays(7)),
    LAST_30_DAYS("30d", "last 30 days", Duration.ofDays(30));

    private final String code;
    private final String label;
    private final Duration length;

    WorkloadPeriod(String code, String label, Duration length) {
        this.code = code;
        this.label = label;
        this.length = length;
    }

    /** Suffix of the workload ID. */
    public String code() {
        return code;
    }

    /** Words of the workload label. */
    public String label() {
        return label;
    }

    /** Length of the period. */
    public Duration length() {
        return length;
    }

    /** Executions recorded in this period. */
    public long of(RecordedRequests requests) {
        return switch (this) {
            case LAST_24_HOURS -> requests.last24h();
            case LAST_7_DAYS -> requests.last7d();
            case LAST_30_DAYS -> requests.last30d();
        };
    }

    /** The period with this code, e.g. {@code 7d}. */
    public static Optional<WorkloadPeriod> ofCode(String code) {
        for (WorkloadPeriod period : values()) {
            if (period.code.equals(code)) {
                return Optional.of(period);
            }
        }
        return Optional.empty();
    }
}
