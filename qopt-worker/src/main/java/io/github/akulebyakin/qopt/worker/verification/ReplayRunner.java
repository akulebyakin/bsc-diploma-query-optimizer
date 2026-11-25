package io.github.akulebyakin.qopt.worker.verification;

import java.nio.file.Path;

import io.github.akulebyakin.qopt.replay.VerificationResult;

/** Runs the replay of one verification on a copy file (ADR 0005); the worker stores what it returns. */
public interface ReplayRunner {

    /**
     * @throws io.github.akulebyakin.qopt.replay.ReplayRefusedException if the suggestion cannot be replayed
     * @throws Exception                                                 for any other failure of the run
     */
    VerificationResult run(ReplaySpec spec, Path snapshotFile) throws Exception;
}
