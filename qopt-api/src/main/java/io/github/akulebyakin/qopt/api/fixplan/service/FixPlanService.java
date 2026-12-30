package io.github.akulebyakin.qopt.api.fixplan.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.fixplan.persistence.EndpointLoad;
import io.github.akulebyakin.qopt.api.fixplan.persistence.FixPlanRow;
import io.github.akulebyakin.qopt.api.fixplan.persistence.FixPlanRows;
import io.github.akulebyakin.qopt.api.fixplan.persistence.HeldTime;
import io.github.akulebyakin.qopt.api.fixplan.persistence.PullRequestRows;
import io.github.akulebyakin.qopt.api.fixplan.persistence.RepositoryConnection;
import io.github.akulebyakin.qopt.api.problem.service.ProblemTexts;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The fix plan of a project (ADR 0091): one list, shared by its members, of the fixes chosen for the next change of
 * the code. Adding a fix is the team's decision for it (ADR 0107). Testing stays an operation of a suggestion; the plan
 * reads the result, adds the change of the code and measures the endpoint in the requests that came after it. A fix
 * that is seen to work keeps its numbers, so reading the plan can write.
 */
@Service
public class FixPlanService {

    static final String NO_ADVICE = "No ready change: work it out from the query and the place in the code.";

    private final FixPlanRows rows;
    private final PullRequestRows pullRequests;
    private final SuggestionService suggestions;
    private final CurrentUser currentUser;
    private final Clock clock;

    public FixPlanService(FixPlanRows rows, PullRequestRows pullRequests, SuggestionService suggestions,
            CurrentUser currentUser, Clock clock) {
        this.rows = rows;
        this.pullRequests = pullRequests;
        this.suggestions = suggestions;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional
    public FixPlanView plan(long projectId) {
        return read(projectId);
    }

    /**
     * Adds a suggestion; one that is in the plan stays as it is.
     *
     * @throws ApiException {@code NOT_FOUND} for a suggestion of another project, {@code SUGGESTION_MERGED} for a
     *                      duplicate merged into another one (ADR 0034), {@code VALIDATION_FAILED} for a problem
     *                      marked "Won't fix"
     */
    @Transactional
    public FixPlanView addSuggestion(long projectId, long suggestionId) {
        SuggestionDetails details = suggestions.ofProject(projectId, List.of(suggestionId)).stream().findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND,
                        "suggestion " + suggestionId + " does not exist in project " + projectId));
        if (details.summary().mergedIntoId() != null) {
            throw SuggestionService.merged(suggestionId, details.summary().mergedIntoId());
        }
        requireNotRejected(details.summary().problemId());
        rows.add(projectId, details.summary().problemId(), suggestionId, currentUser.id().orElse(null));
        return read(projectId);
    }

    /**
     * Adds a problem with its advice alone; one that is in the plan stays as it is.
     *
     * @throws ApiException {@code NOT_FOUND} for a problem of another project, {@code VALIDATION_FAILED} for one marked
     *                      "Won't fix"
     */
    @Transactional
    public FixPlanView addProblem(long projectId, long problemId) {
        if (!rows.isProblemOf(projectId, problemId)) {
            throw new ApiException(ErrorCode.NOT_FOUND,
                    "problem " + problemId + " does not exist in project " + projectId);
        }
        requireNotRejected(problemId);
        rows.add(projectId, problemId, null, currentUser.id().orElse(null));
        return read(projectId);
    }

    /** A problem is either in the plan or rejected, never both (ADR 0107). */
    private void requireNotRejected(long problemId) {
        if (rows.isRejected(problemId)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "problem " + problemId + " is marked \"Won't fix\"");
        }
    }

    /** Removes a fix; the tests and the decision of its suggestion stay. */
    @Transactional
    public FixPlanView remove(long projectId, long fixId) {
        rows.remove(projectId, fixId);
        return read(projectId);
    }

    /**
     * Records that the code was changed; the live check starts again for a fix that was changed before.
     *
     * @throws ApiException {@code VALIDATION_FAILED} when a fix is not in the plan or its suggestion was rejected; then
     *                      none is recorded
     */
    @Transactional
    public FixPlanView codeChanged(long projectId, Set<Long> fixIds) {
        readyForCode(projectId, fixIds);
        rows.codeChanged(projectId, fixIds, currentUser.id().orElse(null), clock.instant());
        return read(projectId);
    }

    /** The code does not have the fix after all: it waits for the change again. Nothing changes for one that does. */
    @Transactional
    public FixPlanView codeNotChanged(long projectId, long fixId) {
        rows.codeNotChanged(projectId, fixId);
        return read(projectId);
    }

    /** Where the application runs, for links of the live check; null or blank forgets it. */
    @Transactional
    public FixPlanView applicationUrl(long projectId, String url) {
        rows.applicationUrl(projectId, url == null || url.isBlank() ? null : url.strip().replaceAll("/+$", ""));
        return read(projectId);
    }

    /**
     * Fixes of the plan that may go into the code.
     *
     * @throws ApiException {@code VALIDATION_FAILED} when one is not in the plan or its suggestion was rejected
     */
    List<PlannedFix> readyForCode(long projectId, Set<Long> fixIds) {
        List<PlannedFix> ready = read(projectId).fixes().stream()
                .filter(f -> fixIds.contains(f.id()) && mayGoIntoCode(f.suggestion())).toList();
        if (fixIds.isEmpty() || ready.size() < fixIds.size()) {
            Set<Long> refused = new TreeSet<>(fixIds);
            ready.forEach(f -> refused.remove(f.id()));
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "not a fix of the plan that may go into the code: " + refused);
        }
        return ready;
    }

    /** The pull request with these fixes was merged (ADR 0092). */
    void merged(long projectId, List<Long> fixIds, Long userId, Instant at) {
        if (!fixIds.isEmpty()) {
            rows.codeChanged(projectId, fixIds, userId, at);
        }
    }

    private FixPlanView read(long projectId) {
        List<FixPlanRow> planned = rows.rows(projectId);
        String repository = pullRequests.connection(projectId).map(RepositoryConnection::repository).orElse(null);
        String applicationUrl = rows.applicationUrl(projectId);
        PullRequestView pullRequest = pullRequests.latest(projectId).map(PullRequestView::of).orElse(null);
        if (planned.isEmpty()) {
            return new FixPlanView(List.of(), null, repository, applicationUrl, pullRequest);
        }
        Map<Long, SuggestionDetails> details = suggestions
                .ofProject(projectId, planned.stream().map(FixPlanRow::suggestionId).filter(Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(d -> d.summary().id(), Function.identity()));
        List<PlannedFix> fixes = new ArrayList<>();
        for (FixPlanRow row : planned) {
            SuggestionDetails suggestion = details.get(row.suggestionId());
            if (suggestion != null || row.suggestionId() == null) {
                fixes.add(fix(row, suggestion));
            }
        }
        return new FixPlanView(fixes, FixInstructions.of(fixes.stream()
                .filter(f -> f.codeChangedAt() == null && mayGoIntoCode(f.suggestion())).toList()),
                repository, applicationUrl, pullRequest);
    }

    /**
     * The team decides what goes into the code (ADR 0110): a test is advice, and the texts say what it showed or that
     * there was none. Only a suggestion that somebody rejected stays out.
     */
    private static boolean mayGoIntoCode(SuggestionDetails suggestion) {
        return suggestion == null || suggestion.summary().status() != RecommendationStatus.REJECTED;
    }

    private PlannedFix fix(FixPlanRow row, SuggestionDetails suggestion) {
        boolean held = row.type() == ProblemType.HELD_CONNECTION;
        boolean measurable = row.endpointId() != null && row.fingerprintId() != null
                && (!held || row.heldBefore() != null);
        boolean changed = row.codeChangedAt() != null && mayGoIntoCode(suggestion);
        boolean fixed = changed && row.fixedAt() != null;
        Instant since = !changed ? null : row.restartedAt() == null ? row.codeChangedAt() : row.restartedAt();
        RecommendationKind kind = suggestion == null ? null : suggestion.summary().kind();
        // a fix that was seen to work is measured again once another start may have taken it out of the code
        boolean measured = since != null && measurable && (!fixed || row.startedAgain());
        EndpointLoad after = measured ? rows.since(row.endpointId(), row.fingerprintId(), since) : EndpointLoad.NONE;
        HeldTime heldAfter = measured && held ? rows.heldSince(row.endpointId(), since) : null;
        LiveCheck now = held && measurable && (measured || since == null)
                ? LiveCheck.ofHeldConnection(row.before(), row.heldBefore(), since, after, heldAfter)
                : LiveCheck.of(row.type(), kind, row.before(), since, after);
        LiveCheck live = fixed
                ? LiveCheck.worked(row.type(), kind, row.before(), row.heldBefore(), row.after(), row.heldAfter()) : now;
        boolean lost = fixed && now.lost();
        FixStep step = step(suggestion, changed, live.result() == LiveCheck.Result.WORKS
                || !measurable && runsNewCode(row));
        Instant fixedAt = fixed ? row.fixedAt() : null;
        if (step == FixStep.DONE && !fixed) {
            fixedAt = clock.instant();
            rows.fixed(row.id(), row.codeChangedAt(), fixedAt, after, heldAfter);
        }
        ProblemTexts.Evidence evidence = new ProblemTexts.Evidence(row.scannedTable(), row.scanFilter(), row.subject(),
                row.endpoint());
        String problemTitle = ProblemTexts.title(row.type(), row.statement(), evidence);
        return new PlannedFix(row.id(), row.problemId(), problemTitle,
                suggestion == null ? ProblemTexts.fixTitle(row.type(), row.statement(), evidence)
                        : suggestion.summary().title(), suggestion,
                suggestion != null ? suggestion.change() : row.advice() != null ? row.advice() : NO_ADVICE,
                step, row.endpoint(),
                ProblemTexts.placeInCode(row.type(), row.className(), row.methodName()), row.lineNumber(), row.statement(),
                row.advice(), row.addedAt(), changed ? row.codeChangedAt() : null,
                changed ? row.codeChangedBy() : null, changed ? row.restartedAt() : null,
                row.pullNumber() == null ? null : new PlannedFix.MergedPull(row.pullNumber(), row.pullUrl()), fixedAt,
                lost ? since : null, live, lost ? now.after() : null);
    }

    /**
     * Whether a fix that no request can show is in use: the application started again after the change. A duplicate
     * index is gone at once, and an application that never reported a start cannot be waited for.
     */
    private static boolean runsNewCode(FixPlanRow row) {
        return row.restartedAt() != null || !row.reportsStarts() || row.type() == ProblemType.DUPLICATE_INDEX;
    }

    static FixStep step(SuggestionDetails suggestion, boolean changed, boolean works) {
        if (changed) {
            return works ? FixStep.DONE : FixStep.CHECK_LIVE;
        }
        if (suggestion == null) {
            return FixStep.CANNOT_TEST;
        }
        RecommendationStatus status = suggestion.summary().status();
        VerdictCode verdict = suggestion.summary().verdict();
        if (suggestion.runningVerificationId() != null) {
            return FixStep.TESTING;
        }
        if (status == RecommendationStatus.ACCEPTED) {
            return FixStep.CHANGE_CODE;
        }
        if (status == RecommendationStatus.REJECTED) {
            return FixStep.REJECTED;
        }
        if (verdict != null) {
            return verdict == VerdictCode.IMPROVES ? FixStep.CHANGE_CODE : FixStep.NO_EFFECT;
        }
        return suggestion.changesData() ? FixStep.CANNOT_TEST : FixStep.TEST;
    }
}
