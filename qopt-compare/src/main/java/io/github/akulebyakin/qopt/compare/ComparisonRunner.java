package io.github.akulebyakin.qopt.compare;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.apache.kafka.common.TopicPartition;

/**
 * Runs a comparison (ADR 0091): both versions and the second process of the old one do the same scenario in rounds, in
 * a random order within each round, each time from the same database. Needs Docker.
 */
public final class ComparisonRunner {

    /** A scheduled job can start while the version gets ready; such a run is repeated this often. */
    private static final int SCHEDULE_ATTEMPTS = 5;
    private static final int MAX_STARTS = 500;

    private final Comparison comparison;
    private final IgnoredFields ignored;
    private final TestBed bed;
    private Map<String, SortedSet<String>> tables;
    /** Found out in the first warm-up round. */
    private boolean onlyReads;
    /** Starts of the scenario in one run, the same for every version. */
    private int starts = 1;

    private ComparisonRunner(Comparison comparison, TestBed bed) {
        this.comparison = comparison;
        this.ignored = new IgnoredFields(comparison.ignoreFields());
        this.bed = bed;
    }

    /**
     * One start of the scenario.
     *
     * @param figures   null when disturbed
     * @param result    null when only the time was taken
     * @param disturbed a scheduled job also ran before the start, so the database holds the work of two runs
     * @param changedData whether the database changed; only known for a checked run
     */
    private record Run(RunFigures figures, Map<String, String> result, boolean disturbed, boolean changedData) {
    }

    /**
     * @param snapshots folder that holds the database copy of the comparison
     * @throws InvalidComparisonException if the copy is missing
     */
    public static ComparisonReport run(Comparison comparison, Path snapshots) throws Exception {
        Path file = snapshots.resolve(comparison.snapshotFile()).normalize();
        if (!file.startsWith(snapshots.normalize()) || !Files.isRegularFile(file)) {
            throw new InvalidComparisonException(List.of("database copy not found: " + comparison.snapshotFile()));
        }
        Instant startedAt = Instant.now();
        try (TestBed bed = TestBed.start(comparison, file)) {
            return new ComparisonRunner(comparison, bed).measure(startedAt);
        }
    }

    private ComparisonReport measure(Instant startedAt) throws Exception {
        tables = commonTables();
        Map<Version, List<Run>> runs = new EnumMap<>(Version.class);
        for (Version v : Version.values()) {
            runs.put(v, new ArrayList<>());
        }
        Random random = new Random(comparison.orderSeed());
        for (int round = -comparison.warmupRuns(); round < comparison.measuredRuns(); round++) {
            List<Version> order = Arrays.asList(Version.values());
            Collections.shuffle(order, random);
            boolean first = round == -comparison.warmupRuns() && round < 0;
            Map<Version, Run> last = new EnumMap<>(Version.class);
            for (Version v : order) {
                // null: only the time counts; the first round looks at every column, also at those that may differ
                last.put(v, once(v, first ? allTables(v)
                        : round >= 0 && round < comparison.checkedRuns() ? tables : null));
                if (round >= 0) {
                    runs.get(v).add(last.get(v));
                }
            }
            if (first) {
                onlyReads = last.values().stream().noneMatch(Run::changedData);
            }
            if (round < 0) {
                starts = starts(last.get(Version.BEFORE).figures(), last.get(Version.CONTROL).figures());
            }
        }
        ResultDifference result = ResultDifference.between(
                results(runs, Version.BEFORE, Version.CONTROL), results(runs, Version.AFTER));
        TimeComparison time = TimeComparison.of(millis(runs, Version.BEFORE), millis(runs, Version.CONTROL),
                millis(runs, Version.AFTER));
        return new ComparisonReport(comparison, time.outcome(result), time, result, side(runs, Version.BEFORE),
                side(runs, Version.CONTROL), side(runs, Version.AFTER),
                comparison.resetDatabase() && !onlyReads, bed.database().evidence().snapshotSha256(),
                bed.database().evidence().serverVersion(), startedAt, Instant.now());
    }

    /** Only a scenario that changes nothing does the same work when it is started again. */
    private int starts(RunFigures before, RunFigures control) {
        if (!onlyReads || comparison.trigger() instanceof Trigger.Schedule) {
            return 1;
        }
        double millis = Math.max(0.1, (before.millis() + control.millis()) / 2);
        return (int) Math.max(1, Math.min(MAX_STARTS, Math.ceil(comparison.minRunMs() / millis)));
    }

    private Map<String, SortedSet<String>> commonTables() throws Exception {
        try (Connection before = bed.connect(Version.BEFORE); Connection after = bed.connect(Version.AFTER)) {
            return DatabaseState.common(DatabaseState.columns(before, ignored), DatabaseState.columns(after, ignored));
        }
    }

    private Run once(Version v, Map<String, SortedSet<String>> compared) throws Exception {
        for (int attempt = 1; attempt <= SCHEDULE_ATTEMPTS; attempt++) {
            Run run = attempt(v, compared);
            if (!run.disturbed()) {
                return run;
            }
        }
        throw new IllegalStateException("\"" + comparison.measure() + "\" runs too often to measure a single run; "
                + "give it a longer interval in \"environment\"");
    }

    private Run attempt(Version v, Map<String, SortedSet<String>> compared) throws Exception {
        boolean check = compared != null;
        if (comparison.resetDatabase() && !onlyReads) {
            bed.resetDatabase(v);
        }
        DatabaseState start = check ? state(v, compared) : null;
        List<String> topics = comparison.kafka() == null ? List.of() : comparison.kafka().outgoingTopics();
        Map<TopicPartition, Long> offsets = check && !topics.isEmpty() ? bed.broker(v).ends(topics) : Map.of();
        boolean scheduled = comparison.trigger() instanceof Trigger.Schedule;
        bed.host().reset(v.id());
        bed.resume(v);
        try {
            bed.awaitReady(v);
            if (scheduled) {
                // a job that was due during the pause runs at once; its events need a moment to arrive
                Thread.sleep(HostServer.QUIET.toMillis());
                if (bed.host().ranBefore(v.id(), comparison.measure(), System.currentTimeMillis())) {
                    return new Run(null, null, true, false);
                }
            } else {
                if (comparison.trigger() instanceof Trigger.Message m) {
                    bed.broker(v).awaitListener(m.topic(), comparison.timeout());
                }
                bed.host().reset(v.id());
            }
            // times of the collector are whole milliseconds
            Thread.sleep(2);
            long notBefore = System.currentTimeMillis();
            Map<String, String> result = new TreeMap<>(trigger(v));
            for (int i = 1; i < starts; i++) {
                trigger(v);
            }
            RunFigures figures = bed.host().awaitRun(v.id(), comparison.measure(), starts, notBefore, comparison.timeout());
            bed.pause(v);
            boolean disturbed = scheduled
                    && (figures.runs() > 1 || bed.host().ranBefore(v.id(), comparison.measure(), notBefore));
            if (!check || disturbed) {
                return new Run(figures, null, disturbed, false);
            }
            Map<String, String> changes = state(v, compared).since(start);
            result.putAll(changes);
            bed.host().calls(v.id()).stream().collect(Collectors.groupingBy(HostServer.Call::address, TreeMap::new,
                            Collectors.mapping(HostServer.Call::body, Collectors.toList())))
                    .forEach((address, bodies) -> result.putAll(outgoing("call " + address, bodies)));
            if (!topics.isEmpty()) {
                bed.broker(v).since(offsets, topics, comparison.timeout())
                        .forEach((topic, messages) -> result.putAll(outgoing("message " + topic, messages)));
            }
            return new Run(figures, result, false, !changes.isEmpty());
        } finally {
            bed.pause(v);
        }
    }

    private Map<String, String> outgoing(String name, List<String> bodies) {
        Map<String, String> fields = new TreeMap<>(JsonFields.digests(name + " ", bodies, ignored));
        fields.put(name + ": number", Integer.toString(bodies.size()));
        return fields;
    }

    private Map<String, SortedSet<String>> allTables(Version v) throws Exception {
        try (Connection c = bed.connect(v)) {
            return DatabaseState.columns(c, new IgnoredFields(List.of()));
        }
    }

    private DatabaseState state(Version v, Map<String, SortedSet<String>> compared) throws Exception {
        try (Connection c = bed.connect(v)) {
            return DatabaseState.read(c, compared);
        }
    }

    /** Starts the scenario; the fields of its response, if it has one. */
    private Map<String, String> trigger(Version v) throws Exception {
        Trigger trigger = comparison.trigger();
        if (trigger instanceof Trigger.Http h) {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(bed.baseUrl(v) + h.path()))
                    .timeout(comparison.timeout()).method(h.method(), h.body() == null
                            ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(h.body()));
            if (h.body() != null && h.headers().keySet().stream().noneMatch("Content-Type"::equalsIgnoreCase)) {
                request.header("Content-Type", "application/json");
            }
            h.headers().forEach(request::header);
            HttpResponse<String> response = bed.http().send(request.build(), HttpResponse.BodyHandlers.ofString());
            Map<String, String> fields = new TreeMap<>(
                    JsonFields.digests("response ", List.of(response.body()), ignored));
            fields.put("response: status", Integer.toString(response.statusCode()));
            return fields;
        }
        if (trigger instanceof Trigger.Message m) {
            bed.broker(v).send(m);
        } else if (trigger instanceof Trigger.Command c) {
            command(v, c.command());
        }
        return Map.of();
    }

    private void command(Version v, List<String> command) throws IOException, InterruptedException {
        File output = File.createTempFile("qopt-compare", ".log");
        try {
            ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output);
            builder.environment().put("QOPT_BASE_URL", bed.baseUrl(v));
            Process process = builder.start();
            if (!process.waitFor(comparison.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("the command did not end within " + comparison.timeout().toSeconds() + " s");
            }
            if (process.exitValue() != 0) {
                String log = new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8);
                throw new IllegalStateException("the command ended with " + process.exitValue() + " for " + v.id()
                        + ":\n" + log.substring(Math.max(0, log.length() - 3000)));
            }
        } finally {
            Files.deleteIfExists(output.toPath());
        }
    }

    private static List<Map<String, String>> results(Map<Version, List<Run>> runs, Version... versions) {
        return Arrays.stream(versions).flatMap(v -> runs.get(v).stream()).map(Run::result)
                .filter(r -> r != null).toList();
    }

    private static double[] millis(Map<Version, List<Run>> runs, Version v) {
        return runs.get(v).stream().mapToDouble(r -> r.figures().millis()).toArray();
    }

    private ComparisonReport.Side side(Map<Version, List<Run>> runs, Version v) {
        return new ComparisonReport.Side(bed.host().appVersion(v.id()), bed.image(v), bed.imageId(v),
                runs.get(v).stream().map(Run::figures).toList());
    }
}
