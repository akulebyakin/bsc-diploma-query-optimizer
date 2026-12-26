package io.github.akulebyakin.qopt.protocol;

import java.util.List;
import java.util.Objects;

/**
 * One scenario that two versions of an application ran under equal conditions (ADR 0093), sent by the command line of
 * {@code qopt-compare}. It carries no response, no row and no value: of the result only the names of the fields that
 * differ, of SQL the normalized text.
 *
 * @param protocolVersion       {@link Protocol#VERSION}
 * @param beforeVersion         the version that is replaced
 * @param afterVersion          the new version
 * @param name                  name of the scenario; {@code null} when it has none
 * @param measure               name of the measured work, as {@link RequestEvent#endpoint()}
 * @param outcome               the answer
 * @param time                  time of the new version divided by the time of the old one
 * @param differentFields       names of the fields of the result that differ; empty when the result is the same
 * @param notCompared           names of the fields that differ between two runs of the old version
 * @param before                figures of the old version
 * @param after                 figures of the new version
 * @param changedStatements     statements that one version sends more often than the other
 * @param finishedAtEpochMillis end of the test, epoch milliseconds
 */
public record VersionTestReport(
        int protocolVersion,
        String beforeVersion,
        String afterVersion,
        String name,
        String measure,
        Outcome outcome,
        TimeRange time,
        List<String> differentFields,
        List<String> notCompared,
        Figures before,
        Figures after,
        List<ChangedStatement> changedStatements,
        long finishedAtEpochMillis) {

    /** What the test says about the new version. */
    public enum Outcome {
        DIFFERENT_RESULT, TOO_NOISY, SLOWER, FASTER, NO_DIFFERENCE, INCONCLUSIVE
    }

    public VersionTestReport {
        Objects.requireNonNull(beforeVersion, "beforeVersion");
        Objects.requireNonNull(afterVersion, "afterVersion");
        Objects.requireNonNull(measure, "measure");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(time, "time");
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        differentFields = List.copyOf(differentFields);
        notCompared = List.copyOf(notCompared);
        changedStatements = List.copyOf(changedStatements);
    }

    /** A ratio of two times with its interval; below 1 means faster. */
    public record TimeRange(double ratio, double ciLower, double ciUpper) {

        public TimeRange {
            // written so that NaN is refused as well
            if (!(ratio > 0 && ciLower > 0 && ciUpper >= ciLower && ciUpper < Double.POSITIVE_INFINITY
                    && ratio < Double.POSITIVE_INFINITY)) {
                throw new IllegalArgumentException("a time ratio must be positive and finite");
            }
        }
    }

    /**
     * One version in the test.
     *
     * @param runs             measured runs
     * @param statementsPerRun mean number of statements
     * @param databaseMs       median time in the database
     * @param responseMs       median time of a whole run
     * @param rowsReadPerRun   mean number of result rows read; {@code null} when they were not counted
     */
    public record Figures(int runs, double statementsPerRun, double databaseMs, double responseMs,
            Double rowsReadPerRun) {

        public Figures {
            if (!(runs > 0 && finite(statementsPerRun) && finite(databaseMs) && finite(responseMs)
                    && (rowsReadPerRun == null || finite(rowsReadPerRun)))) {
                throw new IllegalArgumentException("figures must be finite and not negative");
            }
        }

        private static boolean finite(double value) {
            return value >= 0 && value < Double.POSITIVE_INFINITY;
        }
    }

    /** A statement without its values, and how often one run of each version sends it. */
    public record ChangedStatement(String sql, long before, long after) {

        public ChangedStatement {
            Objects.requireNonNull(sql, "sql");
            if (before < 0 || after < 0) {
                throw new IllegalArgumentException("before and after must not be negative");
            }
        }
    }
}
