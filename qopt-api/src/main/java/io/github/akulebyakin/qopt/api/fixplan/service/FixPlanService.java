package io.github.akulebyakin.qopt.api.fixplan.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.fixplan.persistence.EndpointLoad;
import io.github.akulebyakin.qopt.api.fixplan.persistence.FixPlanRow;
import io.github.akulebyakin.qopt.api.fixplan.persistence.FixPlanRows;
import io.github.akulebyakin.qopt.api.problem.service.ProblemTexts;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionDetails;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The fix plan of a project (ADR 0091): one list, shared by its members, of the suggestions chosen for the next change
 * of the code. Testing and deciding stay the operations of a suggestion; the plan reads their results, adds the change
 * of the code and measures the endpoint in the requests that came after it.
 */
@Service
public class FixPlanService {

    private final FixPlanRows rows;
    private final SuggestionService suggestions;
    private final CurrentUser currentUser;
    private final Clock clock;

    public FixPlanService(FixPlanRows rows, SuggestionService suggestions, CurrentUser currentUser, Clock clock) {
        this.rows = rows;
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
    public FixPlanView add(long projectId, long suggestionId) {
        SuggestionDetails details = suggestions.ofProject(projectId, List.of(suggestionId)).stream().findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND,
                        "suggestion " + suggestionId + " does not exist in project " + projectId));
        if (details.summary().mergedIntoId() != null) {
            throw SuggestionService.merged(suggestionId, details.summary().mergedIntoId());
        }
        rows.add(projectId, suggestionId, currentUser.id().orElse(null));
        return read(projectId);
    }

    /** Removes a suggestion; its tests and its decision stay. */
    @Transactional
    public FixPlanView remove(long projectId, long suggestionId) {
        rows.remove(projectId, suggestionId);
        return read(projectId);
    }

    /**
     * Records that the code was changed; the live check starts again for a fix that was changed before.
     *
     * @throws ApiException {@code VALIDATION_FAILED} when a suggestion is not in the plan, or neither accepted nor
     *                      impossible to test; then none is recorded
     */
    @Transactional
    public FixPlanView codeChanged(long projectId, Set<Long> suggestionIds) {
        Set<Long> refused = new TreeSet<>(suggestionIds);
        read(projectId).fixes().stream()
                .filter(f -> mayGoIntoCode(f.suggestion()))
                .forEach(f -> refused.remove(f.id()));
        if (!refused.isEmpty() || suggestionIds.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "not a fix of the plan that may go into the code: " + refused);
        }
        rows.codeChanged(projectId, suggestionIds, currentUser.id().orElse(null), clock.instant());
        return read(projectId);
    }

    private FixPlanView read(long projectId) {
        List<FixPlanRow> planned = rows.rows(projectId);
        if (planned.isEmpty()) {
            return new FixPlanView(List.of(), null);
        }
        Map<Long, SuggestionDetails> details = suggestions
                .ofProject(projectId, planned.stream().map(FixPlanRow::suggestionId).toList()).stream()
                .collect(Collectors.toMap(s -> s.summary().id(), Function.identity()));
        List<PlannedFix> fixes = new ArrayList<>();
        for (FixPlanRow row : planned) {
            SuggestionDetails suggestion = details.get(row.suggestionId());
            if (suggestion != null) {
                fixes.add(fix(row, suggestion));
            }
        }
        return new FixPlanView(fixes, FixInstructions.of(fixes.stream()
                .filter(f -> f.step() == FixStep.CHANGE_CODE || f.step() == FixStep.CANNOT_TEST).toList()));
    }

    /** An accepted fix, or one of a statement that changes data: no test can run, so only the live check shows it. */
    private static boolean mayGoIntoCode(SuggestionDetails suggestion) {
        RecommendationStatus status = suggestion.summary().status();
        return status == RecommendationStatus.ACCEPTED
                || suggestion.changesData() && status == RecommendationStatus.UNVERIFIED;
    }

    private PlannedFix fix(FixPlanRow row, SuggestionDetails suggestion) {
        boolean measurable = row.endpointId() != null && row.fingerprintId() != null;
        boolean changed = row.codeChangedAt() != null && mayGoIntoCode(suggestion);
        Instant since = !changed ? null : row.restartedAt() == null ? row.codeChangedAt() : row.restartedAt();
        EndpointLoad after = since != null && measurable
                ? rows.since(row.endpointId(), row.fingerprintId(), since) : EndpointLoad.NONE;
        LiveCheck live = LiveCheck.of(suggestion.summary().kind(), row.before(), since, after);
        return new PlannedFix(suggestion, step(suggestion, changed, measurable, live), row.endpoint(),
                ProblemTexts.placeInCode(row.className(), row.methodName()), row.lineNumber(), row.statement(),
                row.addedAt(), changed ? row.codeChangedAt() : null, live);
    }

    static FixStep step(SuggestionDetails suggestion, boolean changed, boolean measurable, LiveCheck live) {
        RecommendationStatus status = suggestion.summary().status();
        VerdictCode verdict = suggestion.summary().verdict();
        if (changed) {
            return !measurable || live.result() == LiveCheck.Result.WORKS ? FixStep.DONE : FixStep.CHECK_LIVE;
        }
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
