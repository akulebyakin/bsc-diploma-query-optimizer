package io.github.akulebyakin.qopt.api.analysis.service;

import java.time.Instant;

/** An accepted request for an analysis; poll the latest analysis until a run newer than {@code requestedAt} exists. */
public record AnalysisRequest(long projectId, Instant requestedAt) {
}
