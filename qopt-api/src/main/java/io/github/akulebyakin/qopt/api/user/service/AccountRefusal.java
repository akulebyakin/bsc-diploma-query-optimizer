package io.github.akulebyakin.qopt.api.user.service;

import io.github.akulebyakin.qopt.commons.error.ErrorCode;

/**
 * The platform refuses an identity that Keycloak authenticated (ADR 0019): {@link ErrorCode#UNAUTHENTICATED} when no
 * platform account belongs to it, {@link ErrorCode#ACCOUNT_DEACTIVATED} when the account is deactivated.
 */
public class AccountRefusal extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ErrorCode code;

    public AccountRefusal(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    /** Code shown to the user ({@code /sign-in?error=<code>}) or sent in the problem. */
    public ErrorCode code() {
        return code;
    }
}
