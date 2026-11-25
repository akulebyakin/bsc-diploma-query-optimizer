package io.github.akulebyakin.qopt.commons.reference;

/** Status of a verification job (US4.1). Codes of the reference table {@code verification_status}; ReferenceDataIT checks that both sets are equal. */
public enum VerificationStatus {
    QUEUED, RUNNING, DONE, FAILED, REFUSED
}
