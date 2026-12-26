package io.github.akulebyakin.qopt.api.version.service;

import java.time.Instant;
import java.util.List;

/**
 * What the tests of two versions under equal conditions say (operation {@code getVersionTests}, ADR 0091).
 *
 * @param tests     the newest test of each scenario: another result first, then the slower ones
 * @param notTested names of recorded work that uses a changed query and was not tested
 */
public record VersionTests(String before, String after, List<Test> tests, List<String> notTested) {

    /** Two versions and the number of scenarios they were tested with. */
    public record Pair(String before, String after, long scenarios, Instant lastTestedAt) {
    }

    /** One test; {@code scenario} is {@code null} when it has no name. */
    public record Test(String scenario, String measure, String outcome, Instant testedAt, Report report) {
    }

    /** The part of the stored {@code VersionTestReport} that the API returns. */
    public record Report(TimeRange time, List<String> differentFields, List<String> notCompared, Figures before,
            Figures after, List<ChangedStatement> changedStatements) {
    }

    /** Time after / before with its interval. */
    public record TimeRange(double ratio, double ciLower, double ciUpper) {
    }

    /** One version in the test; {@code rowsReadPerRun} is {@code null} when rows were not counted. */
    public record Figures(int runs, double statementsPerRun, double databaseMs, double responseMs,
            Double rowsReadPerRun) {
    }

    /** A statement that one version sends more often than the other. */
    public record ChangedStatement(String sql, long before, long after) {
    }
}
