package io.github.akulebyakin.qopt.api.verification.persistence;

import java.time.Instant;
import java.util.Map;

/** A stored scenario version with the masked name of who stored it. */
public record ScenarioVersionRow(long id, long recommendationId, int version, String name,
        Map<String, Object> document, String documentSha256, Instant createdAt, String createdBy) {
}
