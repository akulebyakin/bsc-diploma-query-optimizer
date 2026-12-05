package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.util.Optional;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.verification.service.VerificationResultView;
import io.github.akulebyakin.qopt.api.verification.service.VerificationService;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

/** The result of a verification of the conversation's project, or empty (unknown, other project, no verdict yet). */
final class VerificationReader {

    private VerificationReader() {
    }

    static Optional<VerificationResultView> result(VerificationService verifications, ProblemService problems,
            long verificationId, ToolContext context) {
        VerificationResultView result;
        try {
            result = verifications.result(verificationId);
        } catch (ApiException e) {
            if (e.code() == ErrorCode.NOT_FOUND) {
                return Optional.empty();
            }
            throw e;
        }
        return ProjectScope.problem(problems, result.verification().problemId(), context).map(p -> result);
    }

    static String unknown(long id) {
        return "verification " + id + " does not exist in this project or has no result yet";
    }
}
