package io.github.akulebyakin.qopt.api.problem.persistence;

/**
 * Executions of a problem's statement counted in one part ("bucket") of a time window (ADR 0062).
 *
 * @param problemId  the problem whose statement ran
 * @param bucket     part of the window from 0 (oldest)
 * @param statements statements that started in that part
 */
public record ActivityRow(long problemId, int bucket, long statements) {
}
