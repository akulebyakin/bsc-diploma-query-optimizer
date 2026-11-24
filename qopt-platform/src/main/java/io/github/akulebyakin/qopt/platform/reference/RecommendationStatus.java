package io.github.akulebyakin.qopt.platform.reference;

/**
 * Status of a recommendation; allowed changes are in {@code recommendation_status_transition}. Codes of the reference
 * table {@code recommendation_status}; ReferenceDataIT checks that both sets are equal.
 */
public enum RecommendationStatus {
    UNVERIFIED, VERIFIED, ACCEPTED, REJECTED
}
