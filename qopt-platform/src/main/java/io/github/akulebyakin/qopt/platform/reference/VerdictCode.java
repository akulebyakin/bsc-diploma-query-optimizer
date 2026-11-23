package io.github.akulebyakin.qopt.platform.reference;

/** Outcome of a verification (US4.2, ADR 0006). Codes of the reference table {@code verdict}; ReferenceDataIT checks that both sets are equal. */
public enum VerdictCode {
    IMPROVES, NEUTRAL, DEGRADES, INCONCLUSIVE
}
