package io.github.akulebyakin.qopt.api.suggestion.persistence;

import java.util.Optional;

/** Repository fragment of {@link SuggestionRepository} for the write side of a decision. */
public interface StatusWriter {

    /**
     * Loads the recommendation and locks its row until the transaction ends ({@code PESSIMISTIC_WRITE}), so that two
     * decisions on the same suggestion run one after the other and the second sees the first one's status.
     */
    Optional<RecommendationStatusEntity> lockById(long id);

    /**
     * Sends pending changes now. Called through the repository proxy, so that a refusal by the status trigger arrives
     * inside the service method as Spring's {@link org.springframework.dao.DataIntegrityViolationException}.
     */
    void flushChanges();
}
