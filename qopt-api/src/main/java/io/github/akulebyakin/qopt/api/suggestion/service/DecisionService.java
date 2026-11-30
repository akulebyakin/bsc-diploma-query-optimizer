package io.github.akulebyakin.qopt.api.suggestion.service;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.api.suggestion.persistence.FinishedVerification;
import io.github.akulebyakin.qopt.api.suggestion.persistence.HistoryRow;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationStatusEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.SuggestionRepository;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Operation {@code decide}: a tech lead accepts, rejects or reopens a suggestion (SCR-09), ported from the platform's
 * {@code JdbcVerificationService.decide}. The recommendation row is locked ({@code PESSIMISTIC_WRITE}) before its
 * status is compared with {@code expectedStatus}, so of two decisions sent at the same time one is stored and the
 * other gets 409 {@code DECISION_CONFLICT} (ERR-09). The database checks the transition and writes the history row
 * with the user ({@code qopt.current_user_id}, set for every transaction) and the reason ({@code qopt.status_reason},
 * set here); a transition it refuses is answered with 409, never with 500.
 */
@Service
public class DecisionService {

    /** V-10: a rejection needs a reason of at least this many characters. */
    static final int MIN_REJECT_REASON = 10;
    /** SQLSTATE {@code check_violation}, raised by the status trigger for a transition it does not allow. */
    static final String CHECK_VIOLATION = "23514";

    private final SuggestionRepository suggestions;
    private final SuggestionService reader;

    public DecisionService(SuggestionRepository suggestions, SuggestionService reader) {
        this.suggestions = suggestions;
        this.reader = reader;
    }

    /**
     * Stores a decision and returns the suggestion with its new status and history.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown suggestion; {@code VALIDATION_FAILED} for a rejection
     *                      without a reason or an acceptance without the verdict IMPROVES (I-08);
     *                      {@code DECISION_CONFLICT} when the status is not {@code expectedStatus} any more or does
     *                      not allow the decision; {@code SUGGESTION_MERGED} for a duplicate merged into another
     *                      suggestion (ADR 0034)
     */
    @Transactional
    public SuggestionDetails decide(long suggestionId, DecisionCommand command) {
        RecommendationStatusEntity recommendation = suggestions.lockById(suggestionId)
                .orElseThrow(() -> SuggestionService.notFound(suggestionId));
        if (recommendation.getMergedIntoId() != null) {
            throw SuggestionService.merged(suggestionId, recommendation.getMergedIntoId());
        }
        String reason = normalize(command.reason());
        if (command.decision() == Decision.REJECT) {
            requireRejectReason(reason);
        }
        List<HistoryRow> history = suggestions.history(List.of(suggestionId));
        RecommendationStatus current = recommendation.getStatus();
        RecommendationStatus target = command.decision().target(current);
        if (current != command.expectedStatus() || target == current) {
            throw conflict(current, history, "status is " + current + ", the decision expected "
                    + command.expectedStatus());
        }
        if (command.decision() == Decision.ACCEPT && latestVerdict(suggestionId) != VerdictCode.IMPROVES) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "ACCEPT needs the verdict IMPROVES from the latest finished verification");
        }
        suggestions.setStatusReason(reason == null ? "" : reason);
        recommendation.changeStatus(target);
        try {
            suggestions.flushChanges();
        } catch (DataIntegrityViolationException e) {
            if (!isCheckViolation(e)) {
                throw e;
            }
            throw conflict(current, history, "the database does not allow " + current + " -> " + target);
        }
        return reader.details(suggestionId);
    }

    private VerdictCode latestVerdict(long suggestionId) {
        FinishedVerification latest = reader.latestFinished(List.of(suggestionId)).get(suggestionId);
        return latest == null ? null : latest.verdict();
    }

    private static void requireRejectReason(String reason) {
        if (reason == null) {
            throw reasonError(FieldErrorCode.REQUIRED);
        }
        if (reason.length() < MIN_REJECT_REASON) {
            throw reasonError(FieldErrorCode.TOO_SHORT);
        }
    }

    private static ApiException reasonError(FieldErrorCode code) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, null, Map.of(ProblemFactory.FIELD_ERRORS,
                List.of(new ProblemFactory.FieldErrorItem("reason", code))));
    }

    /** 409 with the current status and who changed it last, when (contract example of {@code decide}). */
    static ApiException conflict(RecommendationStatus current, List<HistoryRow> history, String detail) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("currentStatus", current.name());
        if (!history.isEmpty()) {
            HistoryRow last = history.getLast();
            if (last.changedBy() != null) {
                properties.put("decidedBy", last.changedBy());
            }
            properties.put("decidedAt", last.changedAt());
        }
        return new ApiException(ErrorCode.DECISION_CONFLICT, detail, properties);
    }

    static boolean isCheckViolation(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && CHECK_VIOLATION.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String reason) {
        if (reason == null) {
            return null;
        }
        String stripped = reason.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
