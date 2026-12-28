package io.github.akulebyakin.qopt.api.problem.service;

import java.time.Clock;

import io.github.akulebyakin.qopt.api.problem.persistence.WontFixRows;
import io.github.akulebyakin.qopt.api.security.CurrentUser;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The mark "Won't fix" of one problem (ADR 0099): a tech lead's decision with a reason. The problem leaves the open
 * ones and stays marked when a later analysis finds it again.
 */
@Service
public class WontFixService {

    private final WontFixRows rows;
    private final ProblemService problems;
    private final CurrentUser currentUser;
    private final Clock clock;

    public WontFixService(WontFixRows rows, ProblemService problems, CurrentUser currentUser, Clock clock) {
        this.rows = rows;
        this.problems = problems;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * Marks a problem; a marked one gets the new reason.
     *
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown problem
     */
    @Transactional
    public void mark(long problemId, String reason) {
        problems.requireProblem(problemId);
        rows.mark(problemId, reason, currentUser.id().orElse(null), clock.instant());
    }

    /**
     * Takes the mark back: the problem is open again, or no longer found, as the latest analysis says. Nothing changes
     * for a problem without the mark.
     *
     * @throws io.github.akulebyakin.qopt.api.error.ApiException {@code NOT_FOUND} for an unknown problem
     */
    @Transactional
    public void clear(long problemId) {
        problems.requireProblem(problemId);
        rows.clear(problemId);
    }
}
