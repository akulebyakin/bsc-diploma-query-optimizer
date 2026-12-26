package io.github.akulebyakin.qopt.api.fixplan.service;

/** Where a fix of the plan stands (ADR 0091). */
public enum FixStep {
    /** Not tested yet. */
    TEST,
    /** A verification is queued or running. */
    TESTING,
    /** The statement changes data, so no verification can run (I-06); the change of the code is the next step. */
    CANNOT_TEST,
    /** The test did not show an improvement. */
    NO_EFFECT,
    /** The test shows an improvement; a tech lead decides. */
    ACCEPT,
    /** Rejected by a tech lead. */
    REJECTED,
    /** Accepted; the code has to be changed. */
    CHANGE_CODE,
    /** The code was changed; the platform waits for new requests or they show no effect yet. */
    CHECK_LIVE,
    /** New requests show the effect, or the statements of an endpoint cannot show it. */
    DONE
}
