package io.github.akulebyakin.qopt.replay.measure;

/**
 * Raw measurement of one run.
 *
 * @param wallNanos           client-side wall time of the workload (all repetitions), including the injected latency
 * @param statements          statements sent in the run (all repetitions)
 * @param injectedLatencyNanos statements x configured latency
 * @param waitedLatencyNanos  time actually spent waiting for the latency
 */
public record RunSample(long wallNanos, int statements, long injectedLatencyNanos, long waitedLatencyNanos) {
}
