package io.github.akulebyakin.qopt.api.fixplan.service;

/** Where a fix of the plan stands (ADR 0091). */
public enum FixStep {
    /** Not tested yet; a test is advised, but the code can be changed without it (ADR 0110). */
    TEST,
    /** A verification is queued or running. */
    TESTING,
    /** The statement changes data, so no verification can run (I-06); the change of the code is the next step. */
    CANNOT_TEST,
    /** The test did not show an improvement. */
    NO_EFFECT,
    /** Rejected by a tech lead. */
    REJECTED,
    /** The test shows an improvement, or a tech lead accepted it before ADR 0107; the code has to be changed. */
    CHANGE_CODE,
    /** The code was changed; the platform waits for new requests or they show no effect yet. */
    CHECK_LIVE,
    /** New requests showed the effect, or the application runs the new code and no request can show it. */
    DONE
}
