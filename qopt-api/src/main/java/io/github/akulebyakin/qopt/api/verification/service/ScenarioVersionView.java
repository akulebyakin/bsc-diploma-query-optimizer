package io.github.akulebyakin.qopt.api.verification.service;

import java.time.Instant;
import java.util.Map;

/** A stored scenario version as the API returns it (ADR 0042). */
public record ScenarioVersionView(long id, long suggestionId, int version, String name, Map<String, Object> document,
        String sha256, Instant createdAt, String createdBy) {
}
