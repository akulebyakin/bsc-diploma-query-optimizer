package io.github.akulebyakin.qopt.api.verification.service;

import java.util.Optional;

/**
 * Periods of recorded requests that a verification can replay (SCR-07). The workload ID of the contract is
 * {@code <endpoint>|<code>}, e.g. {@code GET /owners|24h}; the worker replays the suggestion's statement with the
 * parameter shapes recorded for it, so the period only decides whether there is a workload at all (ERR-07).
 */
public enum WorkloadPeriod {

    LAST_24_HOURS("24h", "last 24 hours"),
    LAST_7_DAYS("7d", "last 7 days"),
    LAST_30_DAYS("30d", "last 30 days");

    private final String code;
    private final String label;

    WorkloadPeriod(String code, String label) {
        this.code = code;
        this.label = label;
    }

    /** Suffix of the workload ID. */
    public String code() {
        return code;
    }

    /** Words of the workload label. */
    public String label() {
        return label;
    }

    /** Requests recorded in this period. */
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
