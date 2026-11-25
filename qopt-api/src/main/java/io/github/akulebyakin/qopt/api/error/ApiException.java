package io.github.akulebyakin.qopt.api.error;

import java.util.Map;

import io.github.akulebyakin.qopt.commons.error.ErrorCode;

/**
 * Domain error of the API (ADR 0021): a stable {@link ErrorCode}, which knows its HTTP status, an optional technical
 * detail (never interface text, never personal data) and the extra properties the contract defines for the code, e.g.
 * {@code runningVerificationId} for {@code VERIFICATION_RUNNING}. {@link ApiExceptionHandler} turns it into
 * {@code application/problem+json}.
 */
public class ApiException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ErrorCode code;
    private final transient Map<String, Object> properties;

    public ApiException(ErrorCode code, String detail) {
        this(code, detail, Map.of());
    }

    public ApiException(ErrorCode code, String detail, Map<String, Object> properties) {
        super(detail);
        if (code == null) {
            throw new IllegalArgumentException("code must not be null");
        }
        this.code = code;
        this.properties = Map.copyOf(properties);
    }

    public ErrorCode code() {
        return code;
    }

    /** Extra Problem Details members of this error (contract names, e.g. {@code decidedBy}); never null. */
    public Map<String, Object> properties() {
        return properties;
    }
}
