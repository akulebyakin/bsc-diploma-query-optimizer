package io.github.akulebyakin.qopt.api.verification.service;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** Builds and reads the workload IDs and labels of a suggestion (SCR-07). */
final class Workloads {

    static final char SEPARATOR = '|';
    /** Name used in IDs when the endpoint of the statement is unknown. */
    static final String NO_ENDPOINT = "requests without endpoint";

    private Workloads() {
    }

    static String id(String endpoint, WorkloadPeriod period) {
        return name(endpoint) + SEPARATOR + period.code();
    }

    /** The replay takes the query wherever it ran, so the label names no endpoint (ADR 0086). */
    static String label(WorkloadPeriod period) {
        return "Recorded executions of the query, " + period.label();
    }

    static List<WorkloadOption> options(String endpoint, RecordedRequests requests) {
        return Arrays.stream(WorkloadPeriod.values())
                .map(p -> new WorkloadOption(id(endpoint, p), label(p), p.of(requests)))
                .toList();
    }

    /** The period of a workload ID that belongs to the endpoint; empty for any other text. */
    static Optional<WorkloadPeriod> parse(String endpoint, String workloadId) {
        if (workloadId == null) {
            return Optional.empty();
        }
        int separator = workloadId.lastIndexOf(SEPARATOR);
        if (separator < 0 || !workloadId.substring(0, separator).equals(name(endpoint))) {
            return Optional.empty();
        }
        return WorkloadPeriod.ofCode(workloadId.substring(separator + 1));
    }

    private static String name(String endpoint) {
        return endpoint == null || endpoint.isBlank() ? NO_ENDPOINT : endpoint;
    }
}
