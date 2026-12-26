package io.github.akulebyakin.qopt.api.agent.service;

/** What an agent key allows besides the owner's roles (ADR 0063). */
public enum AgentScope {
    /** Read problems, suggestions, verifications and the connection of the key's project. */
    READ,
    /** Also start verifications, cancel the owner's queued ones and mark planned fixes as changed in the code. */
    VERIFY
}
