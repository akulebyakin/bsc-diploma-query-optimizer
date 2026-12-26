package io.github.akulebyakin.qopt.api.fixplan.persistence;

/**
 * Recorded load of an endpoint and of one statement in it.
 *
 * @param requests   distinct requests of the endpoint
 * @param statements all their statements; a JDBC batch counts once
 * @param executions executions of the problem's statement among them
 * @param durationNs database time of the problem's statement
 */
public record EndpointLoad(long requests, long statements, long executions, long durationNs) {

    public static final EndpointLoad NONE = new EndpointLoad(0, 0, 0, 0);
}
