package io.github.akulebyakin.qopt.api.live.service;

/**
 * What ran a query, by the technology that started the work: unlike {@code EndpointKind}, it tells the message brokers
 * apart. {@link #OTHER} are threads the collector has no name for and statements outside any work, such as at start-up.
 */
public enum QueryOrigin {
    HTTP, KAFKA, RABBIT, JMS, TEMPORAL, JOB, ASYNC, OTHER
}
