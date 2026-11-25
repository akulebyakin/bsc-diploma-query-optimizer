package io.github.akulebyakin.qopt.api.problem.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Key of {@code problem_detection}: the problem and the analysis run that found it. */
@Embeddable
public record ProblemDetectionId(
        @Column(name = "problem_id") Long problemId,
        @Column(name = "analysis_run_id") Long analysisRunId) {
}
