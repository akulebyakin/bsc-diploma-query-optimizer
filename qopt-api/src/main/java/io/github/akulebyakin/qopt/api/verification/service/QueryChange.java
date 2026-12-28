package io.github.akulebyakin.qopt.api.verification.service;

/**
 * One query of a replayed request before and after the change (ADR 0108).
 *
 * @param label  its part in the replay: {@code parent}, {@code child}, {@code batch}, {@code statement 1},
 *               {@code insert} or {@code insert batch}
 * @param before null when the query runs only after the change
 * @param after  null when it runs only before
 */
public record QueryChange(String label, String sql, Load before, Load after) {

    /**
     * @param runs how often one request sends the query
     * @param ms   its part of the median time of a request
     */
    public record Load(double runs, double ms) {
    }
}
