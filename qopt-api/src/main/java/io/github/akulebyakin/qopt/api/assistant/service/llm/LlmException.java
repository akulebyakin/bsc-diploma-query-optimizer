package io.github.akulebyakin.qopt.api.assistant.service.llm;

/**
 * A model call that failed. The message is technical (status, kind) and never contains the prompt, the answer or the
 * key, so it may be logged.
 */
public class LlmException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Why the call failed. */
    public enum Kind {
        /** No answer within the timeout. */
        TIMEOUT(true),
        /** HTTP 429. */
        RATE_LIMITED(true),
        /** HTTP 5xx or a broken connection. */
        SERVER(true),
        /** Another HTTP 4xx (bad key, unknown model, bad request): a retry gives the same answer. */
        CLIENT(false),
        /** HTTP 200 with a body that is not a completion. */
        INVALID_RESPONSE(false);

        private final boolean retryable;

        Kind(boolean retryable) {
            this.retryable = retryable;
        }

        public boolean retryable() {
            return retryable;
        }
    }

    private final Kind kind;

    public LlmException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public LlmException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
