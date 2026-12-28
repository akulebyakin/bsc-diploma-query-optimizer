package io.github.akulebyakin.qopt.replay;

import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.measure.QueryTime;
import io.github.akulebyakin.qopt.replay.measure.Variant;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotEvidence;
import io.github.akulebyakin.qopt.replay.workload.Workload;
import io.github.akulebyakin.qopt.replay.workload.WorkloadStats;

import java.time.Instant;
import java.util.List;

/**
 * Everything needed to judge and repeat a verification (ADR 0005, stored evidence).
 *
 * @param snapshot         container, image, limits, snapshot hash, PostgreSQL version and settings
 * @param measurement      protocol parameters: warm-ups, runs, order seed, per-statement latency, minimum run time
 * @param synthesis        parameter synthesis settings including its seed
 * @param repetitions      workload repetitions per measured run
 * @param calibrationNanos single-execution time used for the repetition calibration
 * @param emptyQueryNanos  median time of an empty query on the before-variant, before the runs (ADR 0074)
 * @param order            order of the measured runs
 * @param beforeDatabase   name of the before-variant database in the snapshot container
 * @param afterDatabase    name of the after-variant database
 * @param change           the DDL (index) or a description of the before and after SQL (N+1)
 * @param statements       how each replayed statement was prepared
 * @param beforeWorkload   one execution of the before workload (statements, child statements, rows, child ids digest)
 * @param afterWorkload    the same for the after workload
 * @param beforePlans      {@code EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)} of each statement on the before-variant,
 *                         first parameter set, after the measured runs (ADR 0044); empty when it failed (see notes)
 * @param afterPlans       the same on the after-variant
 * @param beforeQueries    statements and time of each query in one execution of the before workload: the mean of the
 *                         measured runs (ADR 0108)
 * @param afterQueries     the same for the after workload
 * @param notes            caveats found during the run (container, calibration, row counts)
 */
public record Evidence(SnapshotEvidence snapshot, MeasurementConfig measurement, SynthesisConfig synthesis,
                       int repetitions, long calibrationNanos, long emptyQueryNanos, List<Variant> order, String beforeDatabase,
                       String afterDatabase, String change,
                       List<StatementEvidence> statements, WorkloadStats beforeWorkload, WorkloadStats afterWorkload,
                       List<Workload.Plan> beforePlans, List<Workload.Plan> afterPlans,
                       List<QueryTime> beforeQueries, List<QueryTime> afterQueries, List<String> notes,
                       Instant startedAt, Instant finishedAt) {

    public Evidence {
        order = List.copyOf(order);
        statements = List.copyOf(statements);
        beforePlans = List.copyOf(beforePlans);
        afterPlans = List.copyOf(afterPlans);
        beforeQueries = List.copyOf(beforeQueries);
        afterQueries = List.copyOf(afterQueries);
        notes = List.copyOf(notes);
    }
}
