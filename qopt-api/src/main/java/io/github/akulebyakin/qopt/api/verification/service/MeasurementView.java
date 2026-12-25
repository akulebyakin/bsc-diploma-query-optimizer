package io.github.akulebyakin.qopt.api.verification.service;

/** One measured run: position in the interleaved order, variant ({@code BEFORE} or {@code AFTER}), time of one request. */
public record MeasurementView(int sequenceNo, String variant, double durationMs, int statementCount) {
}
