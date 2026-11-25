package io.github.akulebyakin.qopt.api.suggestion.persistence;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Suggestions ({@code recommendation} and its kind tables): the read queries of {@link SuggestionSearch} and what a
 * decision needs, the row lock and the reason for the history trigger. Recommendations are created by the worker; this
 * service changes only their status.
 */
public interface SuggestionRepository extends Repository<RecommendationEntity, Long>, SuggestionSearch,
        StatusWriter {

    /**
     * Sets {@code qopt.status_reason} for the rest of the transaction ({@code set_config(..., true)}); the history
     * trigger stores it with the status change (an empty text is stored as null).
     */
    @Query(nativeQuery = true, value = "SELECT set_config('qopt.status_reason', :reason, true)")
    String setStatusReason(@Param("reason") String reason);
}
