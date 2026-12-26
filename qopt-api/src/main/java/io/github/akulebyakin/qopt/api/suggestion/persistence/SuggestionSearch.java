package io.github.akulebyakin.qopt.api.suggestion.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;

/**
 * Read queries of the suggestion pages, each with a fixed number of statements whatever the number of rows: list rows
 * come from {@code v_recommendation_overview}, details add the recommendation with its kind table (one polymorphic
 * select), and the verdicts and history of all shown suggestions come in one query each.
 */
public interface SuggestionSearch {

    /** One page of suggestions: the page query and the count query. */
    Page<SuggestionRow> search(SuggestionCriteria criteria);

    /** Every suggestion of a project that is neither rejected nor merged into another one, by ID. */
    List<SuggestionRow> findCurrentRows(long projectId);

    /** One suggestion with its kind-specific columns; empty when unknown. */
    Optional<SuggestionRow> findRow(long recommendationId);

    /** The suggestions of a problem with their kind-specific columns, by ID. */
    List<SuggestionRow> findRowsOfProblem(long problemId);

    /** The given suggestions of a project with their kind-specific columns, by ID; none for an empty list. */
    List<SuggestionRow> findRowsOfProject(long projectId, Collection<Long> recommendationIds);

    /** The current suggestions of several problems, as in the list, by ID; none for an empty list. */
    List<SuggestionRow> findRowsOfProblems(Collection<Long> problemIds);

    /** Finished verifications with a verdict of the given suggestions, latest first. */
    List<FinishedVerification> finishedVerifications(Collection<Long> recommendationIds);

    /** Status history of the given suggestions, oldest first. */
    List<HistoryRow> history(Collection<Long> recommendationIds);

    /** Further problems of the recommendations (ADR 0034), by problem id. */
    List<LinkedProblem> linkedProblems(Collection<Long> recommendationIds);
}
