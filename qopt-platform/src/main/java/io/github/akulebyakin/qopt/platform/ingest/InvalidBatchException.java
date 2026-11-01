package io.github.akulebyakin.qopt.platform.ingest;

/** A batch that violates the contract or a limit. The message names the field, never its content. */
public class InvalidBatchException extends RuntimeException {

    public InvalidBatchException(String message) {
        super(message);
    }
}
