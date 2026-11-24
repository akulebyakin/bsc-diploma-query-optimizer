package io.github.akulebyakin.qopt.platform.verification;

import java.util.List;

import io.github.akulebyakin.qopt.protocol.ParamShape;

/**
 * What the verification job replays for one claimed verification: the suggestion's kind and change, the recorded
 * statement with the parameter shapes of its latest execution (null when none was recorded), the file of the
 * registered database copy and the run settings of the request.
 */
public record ReplaySpec(long verificationId, String kind, String indexDdl, String beforeSql, List<ParamShape> shapes,
                         String snapshotFile, int repetitions, int warmupRuns, long orderSeed, long synthesisSeed) {

    public ReplaySpec {
        shapes = shapes == null ? null : List.copyOf(shapes);
    }
}
