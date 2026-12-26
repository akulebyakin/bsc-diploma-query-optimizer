package io.github.akulebyakin.qopt.api.fixplan.service;

import java.util.List;

/**
 * The fix plan of a project.
 *
 * @param instructions text for an AI agent or a person that changes the code; null when no accepted fix waits for it
 */
public record FixPlanView(List<PlannedFix> fixes, String instructions) {

    public FixPlanView {
        fixes = List.copyOf(fixes);
    }
}
