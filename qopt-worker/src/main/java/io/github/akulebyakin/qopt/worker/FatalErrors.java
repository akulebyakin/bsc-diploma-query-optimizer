package io.github.akulebyakin.qopt.worker;

/**
 * The rule for {@link Error}s inside one job of the worker (a verification, an analysis, one Kafka record).
 * <ul>
 *   <li><b>Fatal</b>: every {@link VirtualMachineError} except {@link StackOverflowError}, that is
 *       {@link OutOfMemoryError}, {@link InternalError} and {@link UnknownError}. After one of them the JVM cannot be
 *       trusted; the worker does not go on with the next job but lets the error propagate. The image starts the JVM
 *       with {@code -XX:+ExitOnOutOfMemoryError} ({@code docker/java-service.Dockerfile}), so an out-of-memory error
 *       ends the process and the container is restarted; any other fatal error stops the listener container, which
 *       Spring Kafka logs at ERROR.</li>
 *   <li><b>Contained</b>: every other error, for example {@link NoClassDefFoundError} and other
 *       {@link LinkageError}s (a missing or broken dependency), {@link AssertionError}, and {@link StackOverflowError}
 *       (deep recursion on an odd statement). The stack is unwound when the error reaches the job's handler, so the
 *       thread is usable again; the job fails and the worker goes on with the next one.</li>
 * </ul>
 */
public final class FatalErrors {

    private FatalErrors() {
    }

    /** True when the throwable means that the JVM is unusable (see the class comment). */
    public static boolean isFatal(Throwable error) {
        return error instanceof VirtualMachineError && !(error instanceof StackOverflowError);
    }
}
