package io.github.akulebyakin.qopt.api.problem.service;

/**
 * The recorded place of a problem in the code.
 *
 * @param className full name of the class; null when none was recorded
 * @param line      null when unknown
 */
public record CodeLocation(long projectId, String className, String methodName, Integer line) {
}
