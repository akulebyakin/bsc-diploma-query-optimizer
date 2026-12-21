package io.github.akulebyakin.qopt.api.suggestion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.suggestion.persistence.FinishedVerification;
import io.github.akulebyakin.qopt.api.suggestion.persistence.HistoryRow;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationStatusEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.SuggestionRepository;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** Rules of {@link DecisionService} without a database; the database side is in {@code SuggestionsApiIT}. */
class DecisionServiceTest {

    static final long ID = 42;
    static final Instant DECIDED_AT = Instant.parse("2026-11-24T10:41:00Z");

    SuggestionRepository repository;
    SuggestionService reader;
    RecommendationStatusEntity row;
    DecisionService service;

    @BeforeEach
    void setUp() {
        repository = mock(SuggestionRepository.class);
        reader = mock(SuggestionService.class);
        row = mock(RecommendationStatusEntity.class);
        when(row.getMergedIntoId()).thenReturn(null);
        service = new DecisionService(repository, reader);
        when(repository.lockById(ID)).thenReturn(Optional.of(row));
        when(repository.history(List.of(ID))).thenReturn(List.of(
                new HistoryRow(ID, 1L, null, RecommendationStatus.UNVERIFIED, DECIDED_AT.minusSeconds(60), null, null),
                new HistoryRow(ID, 2L, RecommendationStatus.UNVERIFIED, RecommendationStatus.VERIFIED, DECIDED_AT,
                        "A. P.", "why")));
    }

    @Test
    void unknownSuggestionIsNotFound() {
        when(repository.lockById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.decide(ID, new DecisionCommand(Decision.ACCEPT, null,
                RecommendationStatus.VERIFIED)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void acceptStoresTheReasonThenTheStatusAndAnswersWithTheDetails() {
        when(row.getStatus()).thenReturn(RecommendationStatus.VERIFIED);
        when(reader.latestFinished(List.of(ID))).thenReturn(Map.of(ID,
                new FinishedVerification(ID, 7L, DECIDED_AT, VerdictCode.IMPROVES, 0.5, null, null)));
        SuggestionDetails details = mock(SuggestionDetails.class);
        when(reader.details(ID)).thenReturn(details);

        assertThat(service.decide(ID, new DecisionCommand(Decision.ACCEPT, "  fine  ", RecommendationStatus.VERIFIED)))
                .isSameAs(details);
        verify(repository).setStatusReason("fine");
        verify(row).changeStatus(RecommendationStatus.ACCEPTED);
        verify(repository).flushChanges();
    }

    @Test
    void withoutReasonTheTriggerGetsAnEmptyText() {
        when(row.getStatus()).thenReturn(RecommendationStatus.ACCEPTED);

        service.decide(ID, new DecisionCommand(Decision.REOPEN, "   ", RecommendationStatus.ACCEPTED));

        verify(repository).setStatusReason("");
        verify(row).changeStatus(RecommendationStatus.VERIFIED);
    }

    @Test
    void staleExpectedStatusIsAConflictWithTheLastChange() {
        when(row.getStatus()).thenReturn(RecommendationStatus.ACCEPTED);

        assertThatThrownBy(() -> service.decide(ID, new DecisionCommand(Decision.ACCEPT, null,
                RecommendationStatus.VERIFIED)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.DECISION_CONFLICT);
                    assertThat(e.properties()).containsEntry("currentStatus", "ACCEPTED")
                            .containsEntry("decidedBy", "A. P.").containsEntry("decidedAt", DECIDED_AT);
                });
        verify(repository, never()).flushChanges();
    }

    @Test
    void conflictWithoutHistoryOrUserCarriesOnlyWhatIsKnown() {
        ApiException withoutHistory = DecisionService.conflict(RecommendationStatus.REJECTED, List.of(), "x");
        assertThat(withoutHistory.properties()).containsOnlyKeys("currentStatus");
        ApiException bySystem = DecisionService.conflict(RecommendationStatus.VERIFIED, List.of(new HistoryRow(ID, 1L,
                RecommendationStatus.UNVERIFIED, RecommendationStatus.VERIFIED, DECIDED_AT, null, null)), "x");
        assertThat(bySystem.properties()).containsOnlyKeys("currentStatus", "decidedAt");
    }

    @Test
    void rejectNeedsAReason() {
        assertThatThrownBy(() -> service.decide(ID, new DecisionCommand(Decision.REJECT, null,
                RecommendationStatus.VERIFIED)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code())
                        .isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> service.decide(ID, new DecisionCommand(Decision.REJECT, " short  ",
                RecommendationStatus.VERIFIED)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.properties()).containsKey("fieldErrors"));
        verify(repository, never()).setStatusReason(anyString());
    }

    @Test
    void acceptWithoutAnyFinishedVerificationIsRefused() {
        when(row.getStatus()).thenReturn(RecommendationStatus.VERIFIED);
        when(reader.latestFinished(List.of(ID))).thenReturn(Map.of());

        assertThatThrownBy(() -> service.decide(ID, new DecisionCommand(Decision.ACCEPT, null,
                RecommendationStatus.VERIFIED)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code())
                        .isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void aTransitionTheTriggerRefusesIsAConflict() {
        when(row.getStatus()).thenReturn(RecommendationStatus.ACCEPTED);
        doThrow(new DataIntegrityViolationException("refused",
                new SQLException("status change ACCEPTED -> REJECTED is not allowed", "23514")))
                .when(repository).flushChanges();

        assertThatThrownBy(() -> service.decide(ID, new DecisionCommand(Decision.REJECT, "long enough reason",
                RecommendationStatus.ACCEPTED)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.DECISION_CONFLICT);
                    assertThat(e.properties()).containsEntry("currentStatus", "ACCEPTED");
                });
    }

    @Test
    void otherIntegrityErrorsAreNotHidden() {
        when(row.getStatus()).thenReturn(RecommendationStatus.ACCEPTED);
        DataIntegrityViolationException foreignKey = new DataIntegrityViolationException("fk",
                new SQLException("violates foreign key", "23503"));
        doThrow(foreignKey).when(repository).flushChanges();

        assertThatThrownBy(() -> service.decide(ID, new DecisionCommand(Decision.REOPEN, null,
                RecommendationStatus.ACCEPTED))).isSameAs(foreignKey);
    }

    @Test
    void checkViolationIsFoundAnywhereInTheCauses() {
        assertThat(DecisionService.isCheckViolation(new RuntimeException(new SQLException("x", "23514")))).isTrue();
        assertThat(DecisionService.isCheckViolation(new RuntimeException("no sql"))).isFalse();
    }
}
