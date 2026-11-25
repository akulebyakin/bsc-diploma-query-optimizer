package io.github.akulebyakin.qopt.api.suggestion.service;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;

/**
 * A decision as the web layer received it.
 *
 * @param reason         free text, at most 500 characters (checked by the web layer); needed for REJECT
 * @param expectedStatus the status the client showed (ERR-09)
 */
public record DecisionCommand(Decision decision, String reason, RecommendationStatus expectedStatus) {
}
