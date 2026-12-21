package io.github.akulebyakin.qopt.commons.reference;

/** Kind of a recommendation (US3.1-US3.4). Codes of the reference table {@code recommendation_kind}; ReferenceDataIT checks that both sets are equal. */
public enum RecommendationKind {
    CREATE_INDEX, N_PLUS_ONE_FIX, QUERY_REWRITE,
    /** Single-row writes of one request sent as one JDBC batch (ADR 0066). */
    BATCH_WRITE
}
