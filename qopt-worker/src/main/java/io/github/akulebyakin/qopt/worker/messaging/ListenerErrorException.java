package io.github.akulebyakin.qopt.worker.messaging;

/**
 * A record whose handling threw a contained {@link Error} ({@link io.github.akulebyakin.qopt.worker.FatalErrors}), for
 * example {@link NoClassDefFoundError} or {@link StackOverflowError}. Spring Kafka stops a listener container for good
 * when an {@code Error} reaches it, so {@link WorkerListeners} wraps the error in this exception: the error handler then
 * sends the record to its dead-letter topic at once (a retry would fail the same way) and the container goes on with
 * the next record.
 */
public class ListenerErrorException extends RuntimeException {

    public ListenerErrorException(String message, Error cause) {
        super(message, cause);
    }
}
