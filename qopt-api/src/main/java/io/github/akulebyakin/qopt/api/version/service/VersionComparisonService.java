package io.github.akulebyakin.qopt.api.version.service;

import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.version.persistence.VersionReads;
import io.github.akulebyakin.qopt.api.version.persistence.VersionReads.WorkRuns;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Change;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Evidence;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Figures;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Ratio;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Side;
import io.github.akulebyakin.qopt.api.version.service.VersionComparison.Work;
import io.github.akulebyakin.qopt.verdict.VerdictCalculator;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Compares the recorded runs of two versions of an application, work by work (ADR 0090). */
@Service
public class VersionComparisonService {

    /** A verdict needs this many runs of the work in each version. */
    public static final int MINIMUM_RUNS = 20;
    /** Newest runs of a work and version that count, so that a busy endpoint does not load every request. */
    static final int NEWEST_RUNS = 1000;

    /** As in the trace before and after a fix (ADR 0065). */
    private static final double FEWER = 0.9;
    private static final double MORE = 1.1;

    private static final Comparator<Work> SLOWER_FIRST = Comparator
            .comparing((Work w) -> w.before() == null || w.after() == null)
            .thenComparing(w -> w.deciding() == null ? null : w.deciding().ratio(),
                    Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(Work::name);

    private final VersionReads reads;
    private final ProjectService projects;

    public VersionComparisonService(VersionReads reads, ProjectService projects) {
        this.reads = reads;
        this.projects = projects;
    }

    /**
     * Versions of the application with runs, the last one used first.
     *
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public List<ApplicationVersion> versions(long projectId) {
        projects.requireExists(projectId);
        return reads.versions(projectId).stream().map(ApplicationVersion::of).toList();
    }

    /**
     * Compares two versions; one without runs gives a side with 0 runs.
     *
     * @param source {@code APPLICATION} or {@code TESTS}: runs of the two are never mixed
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown project
     */
    @Transactional(readOnly = true)
    public VersionComparison compare(long projectId, String source, String before, String after) {
        List<ApplicationVersion> versions = versions(projectId);
        Map<String, WorkRuns> earlier = new LinkedHashMap<>();
        Map<String, WorkRuns> later = new LinkedHashMap<>();
        Map<String, Boolean> names = new LinkedHashMap<>();
        for (WorkRuns runs : reads.works(projectId, source, List.of(before, after), NEWEST_RUNS)) {
            names.put(runs.name(), true);
            if (runs.version().equals(before)) {
                earlier.put(runs.name(), runs);
            }
            if (runs.version().equals(after)) {
                later.put(runs.name(), runs);
            }
        }
        List<Work> works = names.keySet().stream()
                .map(name -> work(name, earlier.get(name), later.get(name)))
                .sorted(SLOWER_FIRST)
                .toList();
        return new VersionComparison("TESTS".equals(source) ? Evidence.TWO_TEST_RUNS : Evidence.MEASURED_IN_USE,
                side(versions, source, before), side(versions, source, after), works);
    }

    private static Side side(List<ApplicationVersion> versions, String source, String version) {
        return versions.stream().filter(v -> v.version().equals(version) && v.source().equals(source)).findFirst()
                .map(v -> new Side(version, v.runs(), v.firstRunAt(), v.lastRunAt()))
                .orElse(new Side(version, 0, null, null));
    }

    private static Work work(String name, WorkRuns before, WorkRuns after) {
        if (before == null || after == null) {
            return new Work(name, figures(before), figures(after), null, null, null);
        }
        return new Work(name, figures(before), figures(after), change(before.statements(), after.statements()),
                ratio(before, after, WorkRuns::databaseTimes), ratio(before, after, WorkRuns::responseTimes));
    }

    private static Figures figures(WorkRuns runs) {
        return runs == null ? null
                : new Figures(runs.runs(), runs.statements(), runs.databaseNs(), runs.responseNs(),
                        runs.heldMaxNs() == null ? null : runs.heldNs(),
                        runs.heldMaxNs() == null ? null : runs.heldMaxNs().doubleValue());
    }

    private static Change change(double before, double after) {
        if (after < before * FEWER) {
            return Change.FEWER;
        }
        return after > before * MORE ? Change.MORE : Change.SAME;
    }

    /** Null with too few runs, or when a run has no time (no SQL): the ratio of logarithms needs positive values. */
    private static Ratio ratio(WorkRuns before, WorkRuns after, Function<WorkRuns, double[]> times) {
        double[] b = times.apply(before);
        double[] a = times.apply(after);
        if (b.length < MINIMUM_RUNS || a.length < MINIMUM_RUNS
                || Arrays.stream(b).anyMatch(t -> t <= 0) || Arrays.stream(a).anyMatch(t -> t <= 0)) {
            return null;
        }
        return Ratio.of(VerdictCalculator.ratio(b, a, VerdictConfig.defaults().withMinRuns(MINIMUM_RUNS)));
    }
}
