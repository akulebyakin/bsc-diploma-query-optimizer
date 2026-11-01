package io.github.akulebyakin.qopt.collector;

/**
 * Decides per HTTP request, not per statement, whether its statements are collected (US1.3 hook), so that N+1
 * detection always sees whole requests. Statements outside a request are always collected. Requests skipped by the
 * sampler are not counted as dropped events.
 */
@FunctionalInterface
public interface Sampler {

    /** Samples every request (MVP default). */
    Sampler ALWAYS = (httpMethod, requestUri) -> true;

    /**
     * @param httpMethod HTTP method of the request
     * @param requestUri request URI without the query string; available only to the in-process decision, never sent
     * @return true if the statements of this request should be collected
     */
    boolean sample(String httpMethod, String requestUri);
}
