package io.github.akulebyakin.qopt.protocol;

/** What the application was running for while the events of a batch were collected (ADR 0076). */
public enum TrafficSource {
    /** normal run of the application */
    APPLICATION,
    /** automated tests: requests are made by a test framework */
    TESTS
}
