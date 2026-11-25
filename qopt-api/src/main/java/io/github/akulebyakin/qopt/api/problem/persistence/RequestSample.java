package io.github.akulebyakin.qopt.api.problem.persistence;

import java.util.List;

/**
 * Evidence of an N+1 problem that is not stored with the detection: the threshold of the analysis run and the
 * statements of one recorded request that ran the repeated statement most often.
 *
 * @param threshold  {@code analysis_run.n_plus_one_threshold}; null when the run is unknown
 * @param statements number of statements in the sample request; 0 when no request was recorded
 * @param repeated   one entry per statement of the request, in order, at most {@link ProblemSearch#MAX_SAMPLE};
 *                   {@code true} marks the repeated statement
 */
public record RequestSample(Integer threshold, int statements, List<Boolean> repeated) {

    public RequestSample {
        repeated = List.copyOf(repeated);
    }
}
