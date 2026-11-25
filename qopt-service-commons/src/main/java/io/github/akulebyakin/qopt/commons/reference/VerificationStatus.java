package io.github.akulebyakin.qopt.commons.reference;

/**
 * Status of a verification job (US4.1). Codes of the reference table {@code verification_status}; ReferenceDataIT
 * checks that both sets are equal. {@code CANCELLED} (V17): cancelled by a user while it was queued.
 */
public enum VerificationStatus {
    QUEUED, RUNNING, DONE, FAILED, REFUSED, CANCELLED
}
