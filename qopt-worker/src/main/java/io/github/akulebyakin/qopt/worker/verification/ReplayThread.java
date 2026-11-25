package io.github.akulebyakin.qopt.worker.verification;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * The one platform thread that runs replays (ADR 0020): measured runs never execute on a virtual thread, whose
 * scheduling would add noise to the measured times (ADR 0005), and never on a Kafka consumer or scheduler thread. One
 * thread also means one replay at a time in this process.
 */
@Component
public class ReplayThread implements DisposableBean {

    static final String NAME = "qopt-replay";

    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name(NAME).daemon(false).factory());

    /**
     * Runs the task on the replay thread and waits for it.
     *
     * @throws Exception the exception the task threw, unwrapped
     */
    public <T> T call(Callable<T> task) throws Exception {
        try {
            return executor.submit(task).get();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception ex) {
                throw ex;
            }
            if (cause instanceof Error err) {
                throw err;
            }
            throw e;
        }
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
    }
}
