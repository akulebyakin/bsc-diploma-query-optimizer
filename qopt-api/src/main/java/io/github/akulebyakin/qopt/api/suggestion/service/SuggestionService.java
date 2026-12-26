package io.github.akulebyakin.qopt.api.suggestion.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.problem.service.ProblemTexts;
import io.github.akulebyakin.qopt.api.problem.service.SuggestionTitles;
import io.github.akulebyakin.qopt.api.suggestion.persistence.FinishedVerification;
import io.github.akulebyakin.qopt.api.suggestion.persistence.HistoryRow;
import io.github.akulebyakin.qopt.api.suggestion.persistence.LinkedProblem;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationOverviewView;
import io.github.akulebyakin.qopt.api.suggestion.persistence.SuggestionCriteria;
import io.github.akulebyakin.qopt.api.suggestion.persistence.SuggestionRepository;
import io.github.akulebyakin.qopt.api.suggestion.persistence.SuggestionRow;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Suggestions (operations {@code listSuggestions}, {@code getSuggestion} and the suggestions of {@code getProblem}),
 * ported from the platform's {@code JdbcVerificationService} and {@code ProblemBrowser}. Every read sends a fixed
 * number of statements: the rows, then the finished verifications and the history of all rows in one query each.
 */
@Service
public class SuggestionService {

    private final SuggestionRepository suggestions;

    public SuggestionService(SuggestionRepository suggestions) {
        this.suggestions = suggestions;
    }

    /** One page of the suggestions of a project; an unknown project has none (the contract has no 404 here). */
    @Transactional(readOnly = true)
    public SuggestionPage listSuggestions(long projectId, RecommendationStatus status, RecommendationKind kind,
            VerdictCode verdict, int page, int size) {
        Page<SuggestionRow> rows = suggestions.search(new SuggestionCriteria(projectId, status, kind, verdict, page,
                size));
        return new SuggestionPage(items(rows.getContent()), page, size, rows.getTotalElements(), rows.getTotalPages());
    }

    /** Every suggestion of a project that was not rejected, by ID (Live page). */
    @Transactional(readOnly = true)
    public List<SuggestionItem> currentSuggestions(long projectId) {
        return items(suggestions.findCurrentRows(projectId));
    }

    private List<SuggestionItem> items(List<SuggestionRow> rows) {
        Map<Long, FinishedVerification> finished = latestFinished(ids(rows));
        Map<Long, List<Long>> linked = linkedProblems(ids(rows));
        return rows.stream()
                .map(row -> summary(row, finished.get(row.overview().getRecommendationId()), linked))
                .toList();
    }

    /**
     * One suggestion with its change and history.
     *
     * @throws ApiException {@code NOT_FOUND} when the suggestion does not exist
     */
    @Transactional(readOnly = true)
    public SuggestionDetails getSuggestion(long suggestionId) {
        return details(suggestionId);
    }

    /** The suggestions of a problem with their changes and histories, by ID (SCR-06). */
    @Transactional(readOnly = true)
    public List<SuggestionDetails> suggestionsOfProblem(long problemId) {
        return details(suggestions.findRowsOfProblem(problemId));
    }

    /** The given suggestions of a project with their changes and histories, by ID; others are left out. */
    @Transactional(readOnly = true)
    public List<SuggestionDetails> ofProject(long projectId, Collection<Long> suggestionIds) {
        List<SuggestionRow> rows = suggestions.findRowsOfProject(projectId, suggestionIds);
        return rows.isEmpty() ? List.of() : details(rows);
    }

    /** The current suggestions of several problems without changes and histories, by ID. */
    @Transactional(readOnly = true)
    public List<SuggestionItem> suggestionsOfProblems(Collection<Long> problemIds) {
        List<SuggestionRow> rows = suggestions.findRowsOfProblems(problemIds);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, FinishedVerification> finished = latestFinished(ids(rows));
        Map<Long, List<Long>> linked = linkedProblems(ids(rows));
        return rows.stream().map(row -> summary(row, finished.get(row.overview().getRecommendationId()), linked))
                .toList();
    }

    /** Details of one suggestion inside the caller's transaction (also the answer of a decision). */
    SuggestionDetails details(long suggestionId) {
        SuggestionRow row = suggestions.findRow(suggestionId).orElseThrow(() -> notFound(suggestionId));
        return details(List.of(row)).getFirst();
    }

    static ApiException notFound(long suggestionId) {
        return new ApiException(ErrorCode.NOT_FOUND, "suggestion " + suggestionId + " does not exist");
    }

    /** 409 for a duplicate merged into another suggestion (V20, ADR 0034); the detail names the survivor. */
    public static ApiException merged(long suggestionId, long survivorId) {
        return new ApiException(ErrorCode.SUGGESTION_MERGED,
                "suggestion " + suggestionId + " was merged into suggestion " + survivorId);
    }

    private List<SuggestionDetails> details(List<SuggestionRow> rows) {
        List<Long> ids = ids(rows);
        Map<Long, FinishedVerification> finished = latestFinished(ids);
        Map<Long, List<Long>> linked = linkedProblems(ids);
        Map<Long, List<StatusChangeEntry>> history = new HashMap<>();
        for (HistoryRow change : suggestions.history(ids)) {
            history.computeIfAbsent(change.recommendationId(), id -> new ArrayList<>())
                    .add(new StatusChangeEntry(change.oldStatus(), change.newStatus(), change.changedAt(),
                            change.changedBy(), change.reason()));
        }
        return rows.stream().map(row -> {
            RecommendationOverviewView overview = row.overview();
            RecommendationEntity recommendation = row.recommendation();
            boolean active = overview.getVerificationStatus() == VerificationStatus.QUEUED
                    || overview.getVerificationStatus() == VerificationStatus.RUNNING;
            return new SuggestionDetails(summary(row, finished.get(overview.getRecommendationId()), linked),
                    SuggestionChanges.change(recommendation), SuggestionChanges.diff(recommendation),
                    SuggestionChanges.expectedEffect(recommendation),
                    ProblemTexts.changesData(recommendation.getKind(), recommendation.getBeforeSql()),
                    active ? overview.getVerificationRunId() : null,
                    history.getOrDefault(overview.getRecommendationId(), List.of()));
        }).toList();
    }

    /** The latest finished verification per suggestion. */
    Map<Long, FinishedVerification> latestFinished(Collection<Long> ids) {
        Map<Long, FinishedVerification> latest = new LinkedHashMap<>();
        // ordered latest first, so the first one per suggestion wins
        for (FinishedVerification verification : suggestions.finishedVerifications(ids)) {
            latest.putIfAbsent(verification.recommendationId(), verification);
        }
        return latest;
    }

    /** Further problems per suggestion (ADR 0034), in problem id order. */
    private Map<Long, List<Long>> linkedProblems(Collection<Long> ids) {
        Map<Long, List<Long>> linked = new HashMap<>();
        for (LinkedProblem link : suggestions.linkedProblems(ids)) {
            linked.computeIfAbsent(link.recommendationId(), id -> new ArrayList<>()).add(link.problemId());
        }
        return linked;
    }

    static SuggestionItem summary(SuggestionRow row, FinishedVerification finished, Map<Long, List<Long>> linked) {
        RecommendationOverviewView overview = row.overview();
        List<Long> problemIds = new ArrayList<>();
        problemIds.add(overview.getProblemId());
        // the primary problem can also be linked from a run in which another problem was the primary one
        linked.getOrDefault(overview.getRecommendationId(), List.of()).stream()
                .filter(id -> !problemIds.contains(id))
                .forEach(problemIds::add);
        String problemTitle = ProblemTexts.title(overview.getProblemType(), row.problemSql(),
                new ProblemTexts.Evidence(row.scannedTable(), row.scanFilter(), row.subject(), null));
        return new SuggestionItem(overview.getRecommendationId(), overview.getProblemId(), problemTitle,
                overview.getKind(), overview.getStatus(), SuggestionTitles.of(overview.getSummary()),
                finished == null ? null : finished.verdict(),
                finished == null || finished.ratio() <= 0 ? null : 1 / finished.ratio(),
                finished == null ? null : millis(finished.beforeMedianNs()),
                finished == null ? null : millis(finished.afterMedianNs()),
                overview.getVerificationRunId(), finished == null ? null : finished.finishedAt(), problemIds,
                overview.getMergedIntoId());
    }

    /** Nanoseconds as milliseconds; null stays null. */
    static Double millis(Double nanos) {
        return nanos == null ? null : nanos / 1_000_000d;
    }

    private static List<Long> ids(List<SuggestionRow> rows) {
        return rows.stream().map(row -> row.overview().getRecommendationId()).toList();
    }
}
