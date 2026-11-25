package io.github.akulebyakin.qopt.api.suggestion.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;

import org.junit.jupiter.api.Test;

class DecisionTest {

    @Test
    void acceptAndRejectHaveOneTarget() {
        for (RecommendationStatus current : RecommendationStatus.values()) {
            assertThat(Decision.ACCEPT.target(current)).isEqualTo(RecommendationStatus.ACCEPTED);
            assertThat(Decision.REJECT.target(current)).isEqualTo(RecommendationStatus.REJECTED);
        }
    }

    @Test
    void reopenReturnsAnAcceptedSuggestionToTestedAndOthersToNotTested() {
        assertThat(Decision.REOPEN.target(RecommendationStatus.ACCEPTED)).isEqualTo(RecommendationStatus.VERIFIED);
        assertThat(Decision.REOPEN.target(RecommendationStatus.REJECTED)).isEqualTo(RecommendationStatus.UNVERIFIED);
        assertThat(Decision.REOPEN.target(RecommendationStatus.VERIFIED)).isEqualTo(RecommendationStatus.UNVERIFIED);
    }
}
