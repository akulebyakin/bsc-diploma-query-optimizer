package io.github.akulebyakin.qopt.api.verification.service;

import java.util.List;
import java.util.Map;

/**
 * The stored versions of a suggestion's scenario, newest first, and the draft to start an edit from: the scenario the
 * worker ran in the newest finished verification of the suggestion (ADR 0042); both draft fields are null without one.
 */
public record ScenarioListView(Map<String, Object> draft, Long draftVerificationId, List<ScenarioVersionView> items) {

    public ScenarioListView {
        items = List.copyOf(items);
    }
}
