package io.github.akulebyakin.qopt.api.security;

import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.springframework.security.core.AuthenticationException;

/**
 * Authentication failure of an identity that Keycloak accepted and the platform refused (unknown or deactivated
 * account, ADR 0019). {@link ProblemSecurityHandlers} answers with its code.
 */
public class AccountRefusedException extends AuthenticationException {

    private static final long serialVersionUID = 1L;

    private final ErrorCode code;

    public AccountRefusedException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    /** {@link ErrorCode#UNAUTHENTICATED} or {@link ErrorCode#ACCOUNT_DEACTIVATED}. */
    public ErrorCode code() {
        return code;
    }
}
