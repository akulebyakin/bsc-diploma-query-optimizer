package io.github.akulebyakin.qopt.api.version.service;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.verdict.TimeRatio;

/**
 * Two versions of an application, compared per kind of work (operation {@code compareVersions}, ADR 0090).
 *
 * @param works the slower ones first, work that only one version ran last
 */
public record VersionComparison(Evidence evidence, Side before, Side after, List<Work> works) {

    /** What the figures come from. Neither is a proof: data, load and machine can differ between the versions. */
    public enum Evidence {
        /** normal runs of both versions */
        MEASURED_IN_USE,
        /** runs of the automated tests of both versions, started by hand */
        TWO_TEST_RUNS
    }

    /** Statements per run, after against before, with the tolerance of ADR 0065. */
    public enum Change {
        FEWER, SAME, MORE
    }

    /** One version; the times are {@code null} without runs. */
    public record Side(String version, long runs, Instant firstRunAt, Instant lastRunAt) {
    }

    /**
     * Figures of one kind of work in one version; {@code responseNs} is {@code null} when it was not measured, and the
     * median and longest time with a connection when no run kept one for 0.1 s (ADR 0098).
     */
    public record Figures(long runs, double statementsPerRun, double databaseNs, Double responseNs, Double heldNs,
            Double heldMaxNs) {
    }

    /** Time after / before with its 95 % interval and the verdict of ADR 0074; below 1 means faster. */
    public record Ratio(double ratio, double ciLower, double ciUpper, VerdictCode verdict) {

        static Ratio of(TimeRatio r) {
            return new Ratio(r.ratio(), r.ciLower(), r.ciUpper(), VerdictCode.valueOf(r.verdict().name()));
        }
    }

    /**
     * One endpoint, job, activity or listener.
     *
     * @param before     {@code null} when only the later version ran it
     * @param after      {@code null} when only the earlier version ran it
     * @param statements {@code null} when one side is missing
     * @param database   time in the database; {@code null} with too few runs or runs without SQL
     * @param response   whole time of a run; {@code null} with too few measured runs
     */
    public record Work(String name, Figures before, Figures after, Change statements, Ratio database,
            Ratio response) {

        /** The whole time decides; the database only where it is all that was measured. {@code null} = too few runs. */
        public VerdictCode verdict() {
            Ratio deciding = deciding();
            return deciding == null ? null : deciding.verdict();
        }

        Ratio deciding() {
            boolean measured = before != null && after != null
                    && (before.responseNs() != null || after.responseNs() != null);
            return measured ? response : database;
        }
    }
}
