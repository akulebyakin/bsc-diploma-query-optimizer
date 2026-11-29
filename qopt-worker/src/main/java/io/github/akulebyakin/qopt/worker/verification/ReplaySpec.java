package io.github.akulebyakin.qopt.worker.verification;

import java.util.List;

import io.github.akulebyakin.qopt.protocol.ParamShape;

/**
 * What the verification job replays for one claimed verification: the suggestion's kind and change, the recorded
 * statement with the parameter shapes of its executions (null when none was recorded), the file of the registered
 * database copy and the run settings of the request.
 *
 * @param shapes             the most frequent combination of parameter shapes among the recorded executions of the
 *                           statement, the newest on a tie (defect E2E-3; before, the latest execution alone decided)
 * @param shapeExecutions    how many recorded executions had exactly these shapes
 * @param recordedExecutions how many executions of the statement were recorded
 */
public record ReplaySpec(long verificationId, String kind, String indexDdl, String beforeSql, List<ParamShape> shapes,
                         String snapshotFile, int repetitions, int warmupRuns, long orderSeed, long synthesisSeed,
                         long shapeExecutions, long recordedExecutions) {

    public ReplaySpec {
        shapes = shapes == null ? null : List.copyOf(shapes);
    }

    /** One recorded execution with the given shapes, none without. */
    public ReplaySpec(long verificationId, String kind, String indexDdl, String beforeSql, List<ParamShape> shapes,
                      String snapshotFile, int repetitions, int warmupRuns, long orderSeed, long synthesisSeed) {
        this(verificationId, kind, indexDdl, beforeSql, shapes, snapshotFile, repetitions, warmupRuns, orderSeed,
                synthesisSeed, shapes == null ? 0 : 1, shapes == null ? 0 : 1);
    }
}
