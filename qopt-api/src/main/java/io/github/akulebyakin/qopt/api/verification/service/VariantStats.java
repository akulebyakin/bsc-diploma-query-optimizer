package io.github.akulebyakin.qopt.api.verification.service;

/** Median and 95th percentile of the measured runs of one variant, and statements per request. */
public record VariantStats(double medianMs, double p95Ms, double queriesPerRequest) {
}
