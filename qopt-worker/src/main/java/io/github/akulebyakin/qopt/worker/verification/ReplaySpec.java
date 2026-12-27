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
 * @param latencyNanos       latency added before every replayed statement ({@code verification_run.latency_ms})
 * @param nPlusOne           for an {@code N_PLUS_ONE_FIX}: the parent statement and the fix; null for other kinds
 * @param scenarioVersionId  stored scenario version the job runs instead of the defaults (ADR 0042); null without
 * @param scenarioDocument   text of that version's document; null without
 * @param batchRows          for a {@code BATCH_WRITE} (ADR 0066): rows one request writes; null for other kinds
 */
public record ReplaySpec(long verificationId, String kind, String indexDdl, String beforeSql, List<ParamShape> shapes,
                         String snapshotFile, int repetitions, int warmupRuns, long orderSeed, long synthesisSeed,
                         long shapeExecutions, long recordedExecutions, long latencyNanos, NPlusOne nPlusOne,
                         Long scenarioVersionId, String scenarioDocument, Integer batchRows) {

    /**
     * The N+1 part of a spec (T1, ADR 0035): the child statement is {@code beforeSql}; the parent statement is the most
     * frequent text and shapes of the parent fingerprint of the problem's latest detection.
     *
     * @param parentSql              parent statement; null when the detection found none
     * @param parentShapes           its most frequent parameter shapes; null without a recorded execution
     * @param parentShapeExecutions  executions of the parent with exactly that text and these shapes
     * @param parentRecorded         executions of the parent fingerprint
     * @param childTable             table of the child statement
     * @param fkColumn               foreign key column compared with the id in the child statement
     * @param parentTable            parent table, null when not resolved
     * @param batchSize              the batch size of the fix ({@code @BatchSize(size = n)}); null when not stored
     * @param afterSqlTemplate       the stored {@code IN} after-variant; null when the rewrite is not safe
     * @param afterSqlNote           why there is no after-variant
     * @param idsPerRun              for rows loaded by their own id (ADR 0098): how many one request or run loads;
     *                               null for a fix of an association
     */
    public record NPlusOne(String parentSql, List<ParamShape> parentShapes, long parentShapeExecutions,
                           long parentRecorded, String childTable, String fkColumn, String parentTable,
                           Integer batchSize, String afterSqlTemplate, String afterSqlNote, Integer idsPerRun) {

        public NPlusOne {
            parentShapes = parentShapes == null ? null : List.copyOf(parentShapes);
        }

        /** The fix of an association. */
        public NPlusOne(String parentSql, List<ParamShape> parentShapes, long parentShapeExecutions,
                        long parentRecorded, String childTable, String fkColumn, String parentTable,
                        Integer batchSize, String afterSqlTemplate, String afterSqlNote) {
            this(parentSql, parentShapes, parentShapeExecutions, parentRecorded, childTable, fkColumn, parentTable,
                    batchSize, afterSqlTemplate, afterSqlNote, null);
        }
    }

    public ReplaySpec {
        shapes = shapes == null ? null : List.copyOf(shapes);
        if (latencyNanos < 0) {
            throw new IllegalArgumentException("latency must not be negative");
        }
        if ((scenarioVersionId == null) != (scenarioDocument == null)) {
            throw new IllegalArgumentException("a scenario version comes with its document");
        }
    }

    /** Without a stored scenario version. */
    public ReplaySpec(long verificationId, String kind, String indexDdl, String beforeSql, List<ParamShape> shapes,
                      String snapshotFile, int repetitions, int warmupRuns, long orderSeed, long synthesisSeed,
                      long shapeExecutions, long recordedExecutions, long latencyNanos, NPlusOne nPlusOne) {
        this(verificationId, kind, indexDdl, beforeSql, shapes, snapshotFile, repetitions, warmupRuns, orderSeed,
                synthesisSeed, shapeExecutions, recordedExecutions, latencyNanos, nPlusOne, null, null, null);
    }

    /** The same spec running the given stored scenario version. */
    public ReplaySpec withScenario(long versionId, String document) {
        return new ReplaySpec(verificationId, kind, indexDdl, beforeSql, shapes, snapshotFile, repetitions,
                warmupRuns, orderSeed, synthesisSeed, shapeExecutions, recordedExecutions, latencyNanos, nPlusOne,
                versionId, document, batchRows);
    }

    /** Without latency and without an N+1 part. */
    public ReplaySpec(long verificationId, String kind, String indexDdl, String beforeSql, List<ParamShape> shapes,
                      String snapshotFile, int repetitions, int warmupRuns, long orderSeed, long synthesisSeed,
                      long shapeExecutions, long recordedExecutions) {
        this(verificationId, kind, indexDdl, beforeSql, shapes, snapshotFile, repetitions, warmupRuns, orderSeed,
                synthesisSeed, shapeExecutions, recordedExecutions, 0, null);
    }

    /** One recorded execution with the given shapes, none without. */
    public ReplaySpec(long verificationId, String kind, String indexDdl, String beforeSql, List<ParamShape> shapes,
                      String snapshotFile, int repetitions, int warmupRuns, long orderSeed, long synthesisSeed) {
        this(verificationId, kind, indexDdl, beforeSql, shapes, snapshotFile, repetitions, warmupRuns, orderSeed,
                synthesisSeed, shapes == null ? 0 : 1, shapes == null ? 0 : 1);
    }
}
