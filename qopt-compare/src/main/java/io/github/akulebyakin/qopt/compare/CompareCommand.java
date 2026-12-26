package io.github.akulebyakin.qopt.compare;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Command line of the comparison (ADR 0093), for a developer's machine or a CI job:
 * <pre>
 *   java -jar qopt-compare-exec.jar validate comparison.json...
 *   java -jar qopt-compare-exec.jar run comparison.json... --snapshots dir [--before image] [--after image]
 *       [--out report.json] [--upload address]
 * </pre>
 * {@code --before} and {@code --after} replace the images of the documents, for a pipeline that has just built them.
 * With several documents {@code --out} is a folder. {@code --upload} sends each result to the platform with the
 * project's access key from the environment variable {@code QOPT_TOKEN}.
 * Exit codes: 0 not worse (or valid), 1 invalid document or usage, 2 slower or a different result, 3 the run failed,
 * 4 too noisy for an answer; of several documents the first in the order 2, 3, 4, 0.
 */
public final class CompareCommand {

    static final int OK = 0;
    static final int INVALID = 1;
    static final int WORSE = 2;
    static final int FAILED = 3;
    static final int NOISY = 4;

    static final String TOKEN = "QOPT_TOKEN";

    private static final Set<String> OPTIONS = Set.of("--snapshots", "--before", "--after", "--out", "--upload");
    private static final List<Integer> WORST_FIRST = List.of(WORSE, FAILED, NOISY, OK);

    private CompareCommand() {
    }

    /** Runs one comparison; replaced in tests, which have no Docker. */
    @FunctionalInterface
    interface Runner {
        ComparisonReport run(Comparison comparison, Path snapshots) throws Exception;
    }

    /** The parsed call. */
    private record Call(String action, List<Path> documents, Map<String, String> options) {

        /** @throws IllegalArgumentException with the reason, when the call is wrong */
        static Call of(String[] args) {
            if (args.length < 2 || !("validate".equals(args[0]) || "run".equals(args[0]))) {
                throw new IllegalArgumentException("usage: validate <comparison.json>... | run <comparison.json>... "
                        + "--snapshots <dir> [--before <image>] [--after <image>] [--out <file, or folder of several>] "
                        + "[--upload <address of the platform>]");
            }
            List<Path> documents = new ArrayList<>();
            Map<String, String> options = new HashMap<>();
            for (int i = 1; i < args.length; i++) {
                if (!args[i].startsWith("--")) {
                    documents.add(Path.of(args[i]));
                } else if (!OPTIONS.contains(args[i]) || i + 1 == args.length) {
                    throw new IllegalArgumentException("unknown option or option without a value: " + args[i]);
                } else {
                    options.put(args[i], args[++i]);
                }
            }
            if (documents.isEmpty()) {
                throw new IllegalArgumentException("no comparison given");
            }
            if ("run".equals(args[0]) && !options.containsKey("--snapshots")) {
                throw new IllegalArgumentException("run needs --snapshots <dir>");
            }
            return new Call(args[0], documents, options);
        }
    }

    public static void main(String[] args) {
        System.exit(execute(args, System.getenv(TOKEN), ComparisonRunner::run, System.out, System.err));
    }

    static int execute(String[] args, String token, Runner runner, PrintStream out, PrintStream err) {
        Call call;
        ReportUpload upload;
        Map<Path, Comparison> comparisons = new LinkedHashMap<>();
        // everything that can be wrong is found before the first run, which takes minutes
        try {
            call = Call.of(args);
            upload = upload(call.options().get("--upload"), token);
            for (Path document : call.documents()) {
                comparisons.put(document, ComparisonReader.read(Files.readString(document, StandardCharsets.UTF_8),
                        call.options().get("--before"), call.options().get("--after")));
            }
        } catch (IOException e) {
            err.println("cannot read a file: " + e.getMessage());
            return INVALID;
        } catch (InvalidComparisonException e) {
            e.problems().forEach(p -> err.println("invalid: " + p));
            return INVALID;
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            return INVALID;
        }
        if ("validate".equals(call.action())) {
            comparisons.values().forEach(c -> out.println("valid comparison " + c.sha256()));
            return OK;
        }
        Path snapshots = Path.of(call.options().get("--snapshots"));
        String output = call.options().get("--out");
        List<Integer> codes = new ArrayList<>();
        for (Map.Entry<Path, Comparison> entry : comparisons.entrySet()) {
            Path file = output == null ? null
                    : comparisons.size() == 1 ? Path.of(output) : Path.of(output, entry.getKey().toFile().getName());
            int code = run(entry.getValue(), snapshots, file, upload, runner, out, err);
            if (code == INVALID || Thread.currentThread().isInterrupted()) {
                return code;
            }
            codes.add(code);
        }
        return WORST_FIRST.stream().filter(codes::contains).findFirst().orElse(OK);
    }

    private static ReportUpload upload(String platform, String token) {
        if (platform == null) {
            return null;
        }
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("--upload needs the project's access key in " + TOKEN);
        }
        return new ReportUpload(platform, token.strip());
    }

    private static int run(Comparison comparison, Path snapshots, Path file, ReportUpload upload, Runner runner,
                           PrintStream out, PrintStream err) {
        try {
            ComparisonReport report = runner.run(comparison, snapshots);
            out.println(report.toText());
            if (file != null) {
                Path folder = file.getParent();
                if (folder != null) {
                    Files.createDirectories(folder);
                }
                Files.writeString(file, report.toJson() + System.lineSeparator(), StandardCharsets.UTF_8);
            }
            return finish(report, upload, err);
        } catch (InvalidComparisonException e) {
            e.problems().forEach(p -> err.println("invalid: " + p));
            return INVALID;
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            err.println("failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return FAILED;
        }
    }

    /** A verdict that fails the pipeline is not hidden by a failed upload. */
    static int finish(ComparisonReport report, ReportUpload upload, PrintStream err) throws InterruptedException {
        int code = exitCode(report.outcome());
        if (upload == null) {
            return code;
        }
        try {
            upload.send(report.toProtocol());
            return code;
        } catch (IOException e) {
            err.println("result not sent: " + e.getMessage());
            return code == OK ? FAILED : code;
        }
    }

    static int exitCode(Outcome outcome) {
        return switch (outcome) {
            case SLOWER, DIFFERENT_RESULT -> WORSE;
            case TOO_NOISY -> NOISY;
            case FASTER, NO_DIFFERENCE, INCONCLUSIVE -> OK;
        };
    }
}
