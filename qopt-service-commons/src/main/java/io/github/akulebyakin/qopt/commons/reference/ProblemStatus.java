package io.github.akulebyakin.qopt.commons.reference;

/** Status of a problem across analysis runs. Codes of the reference table {@code problem_status}; ReferenceDataIT checks that both sets are equal. */
public enum ProblemStatus {
    OPEN, NOT_DETECTED,
    /** Set and taken back by a tech lead with a reason (ADR 0099); an analysis run does not change it. */
    WONT_FIX
}
