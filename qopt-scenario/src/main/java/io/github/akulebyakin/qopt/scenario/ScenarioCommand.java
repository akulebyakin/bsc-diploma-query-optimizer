package io.github.akulebyakin.qopt.scenario;

import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.VerificationResult;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Command line of the headless runner (ADR 0026):
 * <pre>
 *   java -jar qopt-scenario-exec.jar validate scenario.json
 *   java -jar qopt-scenario-exec.jar run scenario.json --snapshots dir [--out result.json]
 * </pre>
 * Exit codes: 0 done (or valid), 1 invalid scenario or usage, 2 refused (the change cannot be replayed honestly),
 * 3 the run failed.
 */
public final class ScenarioCommand {

    static final int OK = 0;
    static final int INVALID = 1;
    static final int REFUSED = 2;
    static final int FAILED = 3;

    private ScenarioCommand() {
    }

    public static void main(String[] args) {
        System.exit(execute(args, System.out, System.err));
    }

    static int execute(String[] args, PrintStream out, PrintStream err) {
        if (args.length < 2 || !("validate".equals(args[0]) || "run".equals(args[0]))) {
            err.println("usage: validate <scenario.json> | run <scenario.json> --snapshots <dir> [--out <result.json>]");
            return INVALID;
        }
        Scenario scenario;
        try {
            scenario = ScenarioReader.read(Files.readString(Path.of(args[1]), StandardCharsets.UTF_8));
        } catch (IOException e) {
            err.println("cannot read " + args[1] + ": " + e.getMessage());
            return INVALID;
        } catch (InvalidScenarioException e) {
            e.problems().forEach(p -> err.println("invalid: " + p));
            return INVALID;
        }
        if ("validate".equals(args[0])) {
            out.println("valid scenario " + scenario.sha256() + " (" + scenario.kind() + ")");
            return OK;
        }
        Path snapshots = option(args, "--snapshots");
        Path output = option(args, "--out");
        if (snapshots == null) {
            err.println("run needs --snapshots <dir>");
            return INVALID;
        }
        try {
            VerificationResult result = ScenarioRunner.run(scenario, snapshots);
            String json = ScenarioResults.toJson(scenario, result);
            if (output == null) {
                out.println(json);
            } else {
                Files.writeString(output, json + System.lineSeparator(), StandardCharsets.UTF_8);
                out.println(result.verdict().verdict() + " ratio " + result.verdict().ratio() + " -> " + output);
            }
            return OK;
        } catch (ReplayRefusedException e) {
            err.println("refused: " + e.getMessage());
            return REFUSED;
        } catch (Exception e) {
            err.println("failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return FAILED;
        }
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
