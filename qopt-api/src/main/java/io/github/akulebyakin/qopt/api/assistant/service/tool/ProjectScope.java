package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.util.Optional;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.problem.service.ProblemDetails;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

/**
 * Keeps every tool inside the conversation's project: an object of another project reads as unknown, exactly like an
 * id that does not exist, so the model learns nothing about other projects.
 */
final class ProjectScope {

    private ProjectScope() {
    }

    static Optional<ProblemDetails> problem(ProblemService problems, long problemId, ToolContext context) {
        try {
            ProblemDetails details = problems.getProblem(problemId);
            return details.projectId() == context.projectId() ? Optional.of(details) : Optional.empty();
        } catch (ApiException e) {
            if (e.code() == ErrorCode.NOT_FOUND) {
                return Optional.empty();
            }
            throw e;
        }
    }

    static String unknown(String kind, long id) {
        return kind + " " + id + " does not exist in this project";
    }
}
