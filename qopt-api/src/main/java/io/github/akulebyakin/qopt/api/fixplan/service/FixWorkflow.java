package io.github.akulebyakin.qopt.api.fixplan.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** The file {@code qopt-fix.yml}, in which Claude Code changes the code (ADR 0092), for one repository. */
final class FixWorkflow {

    /** One label of a runner, as GitHub allows it; nothing else may get into the file. */
    static final String LABEL = "^[A-Za-z0-9][A-Za-z0-9_.-]*$";

    private static final String TEMPLATE = read();
    private static final String BOT = "allowed_bots: \"QOPT_APP\"";

    private FixWorkflow() {
    }

    /**
     * @param labels labels of the runner, at least one
     * @param bot    name of the GitHub App that starts the workflow, empty when a person's token does
     */
    static String of(List<String> labels, String bot) {
        if (labels.isEmpty() || !labels.stream().allMatch(l -> l.matches(LABEL))) {
            throw new IllegalArgumentException("not labels of a runner");
        }
        return TEMPLATE.replace("QOPT_RUNNER", labels.size() == 1 ? labels.getFirst()
                : "[" + String.join(", ", labels) + "]").replace(BOT, bots(bot));
    }

    /** True when the workflow lets this App start it: claude-code-action refuses every bot that is not named. */
    static boolean lets(String bot, String workflow) {
        return workflow.contains(bots(bot));
    }

    private static String bots(String bot) {
        return BOT.replace("QOPT_APP", bot);
    }

    private static String read() {
        try (InputStream file = FixWorkflow.class.getResourceAsStream("/github/" + GitHubClient.WORKFLOW)) {
            return new String(file.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
