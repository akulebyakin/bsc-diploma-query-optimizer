package io.github.akulebyakin.qopt.compare;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A comparison of two versions of an application, schema version 1 (ADR 0091); members the document left out have the
 * defaults of {@code comparison.schema.json}.
 *
 * @param measure      name of the run to compare, as the collector reports it
 * @param minRunMs     a run of a scenario that only reads starts it often enough to last about this long
 * @param checkedRuns  how many of the measured runs are also compared by their result
 * @param ignoreFields column and JSON field names that may differ
 * @param kafka        null when the application needs no broker
 * @param sha256       SHA-256 of the document text, which identifies the comparison in a report
 */
public record Comparison(String name, String beforeImage, String afterImage, String snapshotFile, Trigger trigger,
                         String measure, int warmupRuns, int measuredRuns, int minRunMs, int checkedRuns, boolean resetDatabase,
                         List<String> ignoreFields, long orderSeed, Duration timeout, Application application,
                         List<FakeService> services, Kafka kafka, List<Support> containers, String sha256) {

    public Comparison {
        Objects.requireNonNull(beforeImage, "beforeImage");
        Objects.requireNonNull(afterImage, "afterImage");
        Objects.requireNonNull(snapshotFile, "snapshotFile");
        Objects.requireNonNull(trigger, "trigger");
        Objects.requireNonNull(measure, "measure");
        if (checkedRuns > measuredRuns) {
            throw new IllegalArgumentException("checkedRuns must not exceed measuredRuns");
        }
        if (trigger instanceof Trigger.Message && kafka == null) {
            throw new IllegalArgumentException("a message trigger needs \"kafka\"");
        }
        ignoreFields = List.copyOf(ignoreFields);
        services = List.copyOf(services);
        containers = List.copyOf(containers);
    }

    /** Settings that both versions share. */
    public record Application(int port, String readyPath, Duration startup, double cpus, long memoryBytes,
                              Map<String, String> environment) {
        public Application {
            environment = Map.copyOf(environment);
        }
    }

    /**
     * Fake external service with a fixed delay.
     *
     * @param method null for any
     * @param path   exact path, or a prefix that ends in {@code *}
     */
    public record FakeService(String method, String path, int status, String body, Duration delay) {

        boolean answers(String requestMethod, String requestPath) {
            boolean pathFits = path.endsWith("*") ? requestPath.startsWith(path.substring(0, path.length() - 1))
                    : requestPath.equals(path);
            return pathFits && (method == null || method.equals(requestMethod));
        }
    }

    /** A broker per version; the messages of the topics are part of the result. */
    public record Kafka(List<String> outgoingTopics) {
        public Kafka {
            outgoingTopics = List.copyOf(outgoingTopics);
        }
    }

    /** Another container the application needs, one per version. */
    public record Support(String name, String image, List<String> command, Map<String, String> environment) {
        public Support {
            command = List.copyOf(command);
            environment = Map.copyOf(environment);
        }
    }
}
