package io.github.akulebyakin.qopt.api.fixplan.service;

import java.util.List;

/**
 * The fix plan of a project.
 *
 * @param instructions text for an AI agent or a person that changes the code; null when no accepted fix waits for it
 * @param repository   the connected GitHub repository; null without one (ADR 0092)
 * @param applicationUrl where the application runs, without a slash at the end; null when nobody has said it
 * @param pullRequest  the newest change started from the plan; null before the first
 */
public record FixPlanView(List<PlannedFix> fixes, String instructions, String repository,
        String applicationUrl, PullRequestView pullRequest) {

    public FixPlanView {
        fixes = List.copyOf(fixes);
    }
}
