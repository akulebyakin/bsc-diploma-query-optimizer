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
import io.github.akulebyakin.qopt.api.fixplan.persistence.PullRequestRows;
import io.github.akulebyakin.qopt.api.fixplan.persistence.RepositoryConnection;
import io.github.akulebyakin.qopt.api.problem.service.ProblemTexts;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The fix plan of a project (ADR 0091): one list, shared by its members, of the fixes chosen for the next change of
 * the code. Testing and deciding stay the operations of a suggestion; the plan reads their results, adds the change
 * of the code and measures the endpoint in the requests that came after it.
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

    @Transactional(readOnly = true)
    public FixPlanView plan(long projectId) {
        return read(projectId);
    }

    /**
     * Adds a suggestion; one that is in the plan stays as it is.
     *
     * @throws ApiException {@code NOT_FOUND} for a suggestion of another project, {@code SUGGESTION_MERGED} for a
     *                      duplicate merged into another one (ADR 0034)
     */
    @Transactional
    public FixPlanView addSuggestion(long projectId, long suggestionId) {
        SuggestionDetails details = suggestions.ofProject(projectId, List.of(suggestionId)).stream().findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND,
                        "suggestion " + suggestionId + " does not exist in project " + projectId));
        if (details.summary().mergedIntoId() != null) {
            throw SuggestionService.merged(suggestionId, details.summary().mergedIntoId());
        }
        rows.add(projectId, details.summary().problemId(), suggestionId, currentUser.id().orElse(null));
        return read(projectId);
    }

    /**
     * Adds a problem with its advice alone; one that is in the plan stays as it is.
     *
     * @throws ApiException {@code NOT_FOUND} for a problem of another project
     */
    @Transactional
    public FixPlanView addProblem(long projectId, long problemId) {
        if (!rows.isProblemOf(projectId, problemId)) {
            throw new ApiException(ErrorCode.NOT_FOUND,
                    "problem " + problemId + " does not exist in project " + projectId);
        }
        rows.add(projectId, problemId, null, currentUser.id().orElse(null));
        return read(projectId);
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
     * @throws ApiException {@code VALIDATION_FAILED} when a fix is not in the plan, or neither accepted nor impossible
     *                      to test; then none is recorded
     */
    @Transactional
    public FixPlanView codeChanged(long projectId, Set<Long> fixIds) {
        readyForCode(projectId, fixIds);
        rows.codeChanged(projectId, fixIds, currentUser.id().orElse(null), clock.instant());
        return read(projectId);
    }

    /**
     * Fixes of the plan that may go into the code.
     *
     * @throws ApiException {@code VALIDATION_FAILED} when one is not in the plan, or neither accepted nor impossible
     *                      to test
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
        PullRequestView pullRequest = pullRequests.latest(projectId).map(PullRequestView::of).orElse(null);
        if (planned.isEmpty()) {
            return new FixPlanView(List.of(), null, repository, pullRequest);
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
                .filter(f -> f.step() == FixStep.CHANGE_CODE || f.step() == FixStep.CANNOT_TEST).toList()), repository, pullRequest);
    }

    /**
     * An accepted fix, or one that no test can measure, so only the live check shows it: of a statement that changes
     * data, or advice without a suggestion.
     */
    private static boolean mayGoIntoCode(SuggestionDetails suggestion) {
        if (suggestion == null) {
            return true;
        }
        RecommendationStatus status = suggestion.summary().status();
        return status == RecommendationStatus.ACCEPTED
                || suggestion.changesData() && status == RecommendationStatus.UNVERIFIED;
    }

    private PlannedFix fix(FixPlanRow row, SuggestionDetails suggestion) {
        boolean held = row.type() == ProblemType.HELD_CONNECTION;
        boolean measurable = row.endpointId() != null && row.fingerprintId() != null
                && (!held || row.heldBefore() != null);
        boolean changed = row.codeChangedAt() != null && mayGoIntoCode(suggestion);
        Instant since = !changed ? null : row.restartedAt() == null ? row.codeChangedAt() : row.restartedAt();
        EndpointLoad after = since != null && measurable
                ? rows.since(row.endpointId(), row.fingerprintId(), since) : EndpointLoad.NONE;
        LiveCheck live = held && measurable
                ? LiveCheck.ofHeldConnection(row.before(), row.heldBefore(), since, after,
                        since == null ? null : rows.heldSince(row.endpointId(), since))
                : LiveCheck.of(suggestion == null ? null : suggestion.summary().kind(), row.before(), since, after);
        String problemTitle = ProblemTexts.title(row.type(), row.statement(),
                new ProblemTexts.Evidence(row.scannedTable(), row.scanFilter(), row.subject(), row.endpoint()));
        return new PlannedFix(row.id(), row.problemId(), problemTitle,
                suggestion == null ? problemTitle : suggestion.summary().title(), suggestion,
                suggestion != null ? suggestion.change() : row.advice() != null ? row.advice() : NO_ADVICE,
                step(suggestion, changed, measurable, live), row.endpoint(),
                ProblemTexts.placeInCode(row.type(), row.className(), row.methodName()), row.lineNumber(), row.statement(),
                row.advice(), row.addedAt(), changed ? row.codeChangedAt() : null, live);
    }

    static FixStep step(SuggestionDetails suggestion, boolean changed, boolean measurable, LiveCheck live) {
        if (changed) {
            return !measurable || live.result() == LiveCheck.Result.WORKS ? FixStep.DONE : FixStep.CHECK_LIVE;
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
            return verdict == VerdictCode.IMPROVES ? FixStep.ACCEPT : FixStep.NO_EFFECT;
        }
        return suggestion.changesData() ? FixStep.CANNOT_TEST : FixStep.TEST;
    }
}
