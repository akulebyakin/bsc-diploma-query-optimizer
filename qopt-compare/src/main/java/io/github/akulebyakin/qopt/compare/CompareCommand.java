package io.github.akulebyakin.qopt.compare;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Command line of the comparison (ADR 0091), for a developer's machine or a CI job:
 * <pre>
 *   java -jar qopt-compare-exec.jar validate comparison.json
 *   java -jar qopt-compare-exec.jar run comparison.json --snapshots dir [--out report.json]
 * </pre>
 * Exit codes: 0 not worse (or valid), 1 invalid document or usage, 2 slower or a different result, 3 the run failed,
 * 4 too noisy for an answer.
 */
public final class CompareCommand {

    static final int OK = 0;
    static final int INVALID = 1;
    static final int WORSE = 2;
    static final int FAILED = 3;
    static final int NOISY = 4;

    private CompareCommand() {
    }

    public static void main(String[] args) {
        System.exit(execute(args, System.out, System.err));
    }

    static int execute(String[] args, PrintStream out, PrintStream err) {
        if (args.length < 2 || !("validate".equals(args[0]) || "run".equals(args[0]))) {
            err.println("usage: validate <comparison.json> | run <comparison.json> --snapshots <dir> [--out <report.json>]");
            return INVALID;
        }
        Path snapshots = option(args, "--snapshots");
        Path output = option(args, "--out");
        try {
            Comparison comparison = ComparisonReader.read(Files.readString(Path.of(args[1]), StandardCharsets.UTF_8));
            if ("validate".equals(args[0])) {
                out.println("valid comparison " + comparison.sha256());
                return OK;
            }
            if (snapshots == null) {
                err.println("run needs --snapshots <dir>");
                return INVALID;
            }
            ComparisonReport report = ComparisonRunner.run(comparison, snapshots);
            if (output != null) {
                Files.writeString(output, report.toJson() + System.lineSeparator(), StandardCharsets.UTF_8);
            }
            out.println(report.toText());
            return exitCode(report.outcome());
        } catch (IOException e) {
            err.println("cannot read or write a file: " + e.getMessage());
            return INVALID;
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

    static int exitCode(Outcome outcome) {
        return switch (outcome) {
            case SLOWER, DIFFERENT_RESULT -> WORSE;
            case TOO_NOISY -> NOISY;
            case FASTER, NO_DIFFERENCE, INCONCLUSIVE -> OK;
        };
    }

    private static Path option(String[] args, String name) {
        for (int i = 2; i < args.length - 1; i++) {
            if (name.equals(args[i])) {
                return Path.of(args[i + 1]);
            }
        }
        return null;
    }
}
