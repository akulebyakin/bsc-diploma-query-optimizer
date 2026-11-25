package io.github.akulebyakin.qopt.worker.messaging;

/**
 * A record that is not a valid event of its topic (bad JSON, missing field, unknown schema version). Retrying cannot
 * help, so the error handler sends it to the dead-letter topic at once.
 */
public class UnreadableEventException extends RuntimeException {

    public UnreadableEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
