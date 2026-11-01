package io.github.akulebyakin.qopt.replay.measure;

/** Executes one run of a variant: the workload {@code repetitions} times inside one transaction that is rolled back. */
@FunctionalInterface
public interface RunExecutor {

    RunSample run(int repetitions) throws Exception;
}
