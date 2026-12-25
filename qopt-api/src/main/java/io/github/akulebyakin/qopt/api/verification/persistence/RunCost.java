package io.github.akulebyakin.qopt.api.verification.persistence;

/**
 * What one request or background run spends in a statement (ADR 0084).
 *
 * @param endpoint    name of the endpoint or the background work
 * @param runs        recorded requests or runs that sent the statement
 * @param statementNs mean time in the statement per run
 * @param databaseNs  mean time in the database per run
 */
public record RunCost(String endpoint, long runs, double statementNs, double databaseNs) {
}
