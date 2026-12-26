package io.github.akulebyakin.qopt.commons.error;

/**
 * Stable error codes of the API (field {@code code} of the RFC 9457 problem in {@code docs/api/openapi.yaml}) with
 * the HTTP status each one is returned with. {@code ErrorCodeTest} checks the set against the contract.
 */
public enum ErrorCode {
    /** Not signed in or session ended. */
    UNAUTHENTICATED(401),
    /** Account deactivated; sign-in refused after Keycloak authenticated the user (ERR-02). */
    ACCOUNT_DEACTIVATED(403),
    /** Role missing (ERR-08, ERR-17). */
    FORBIDDEN(403),
    /** Unknown ID (ERR-18), or a project the user may not open (ADR 0073): both answer alike. */
    NOT_FOUND(404),
    /** Field errors. */
    VALIDATION_FAILED(422),
    /** Request body is not readable JSON (syntax error); field type errors stay {@link #VALIDATION_FAILED}. */
    MALFORMED_REQUEST(400),
    /** HTTP method not supported by the resource. */
    METHOD_NOT_ALLOWED(405),
    /** None of the media types in Accept can be produced. */
    NOT_ACCEPTABLE(406),
    /** Content-Type of the request body is not supported. */
    UNSUPPORTED_MEDIA_TYPE(415),
    /** Project name already used in any letter case (ERR-03). */
    PROJECT_NAME_TAKEN(409),
    /** The suggestion was decided by someone else in the meantime (ERR-09). */
    DECISION_CONFLICT(409),
    /** A verification of the suggestion is already queued or running (ERR-06). */
    VERIFICATION_RUNNING(409),
    /** Cancel requested for a verification that is no longer queued . */
    VERIFICATION_NOT_CANCELLABLE(409),
    /** The suggestion is a duplicate merged into another one (V20, ADR 0034); verify or decide the survivor. */
    SUGGESTION_MERGED(409),
    /** No database copy in the project (ERR-05). */
    NO_SNAPSHOT(422),
    /** No recorded requests in the period (ERR-07). */
    NO_WORKLOAD(422),
    /** The suggestion's statement changes data, and the replay runs read queries only (I-06, ADR 0005). */
    STATEMENT_CHANGES_DATA(422),
    /** A scenario document that fails the schema or whose change is not the suggestion's (ADR 0042). */
    INVALID_SCENARIO(422),
    /** The same dump file is already registered (ERR-14). */
    SNAPSHOT_EXISTS(409),
    /** The dump file is not in the snapshot folder (V-16). */
    SNAPSHOT_NOT_IN_FOLDER(422),
    /** Not a custom-format dump (V-12). */
    SNAPSHOT_FORMAT(422),
    /** Unsupported PostgreSQL version of the dump (ERR-15). */
    SNAPSHOT_VERSION(422),
    /** The dump is larger than an upload may be; the problem carries maxBytes (ADR 0078). */
    SNAPSHOT_TOO_LARGE(422),
    /** The server has no room for the upload next to its reserve (ADR 0078). */
    SNAPSHOT_NO_SPACE(422),
    /** The part does not start where the stored bytes end; the problem carries offset (ADR 0078). */
    SNAPSHOT_UPLOAD_OFFSET(409),
    /** A queued or running verification uses the copy, so it cannot be deleted now (ADR 0078). */
    SNAPSHOT_IN_USE(409),
    /** E-mail already used in any letter case (ERR-16). */
    EMAIL_TAKEN(409),
    /** An administrator tried to deactivate the own account or remove its ADMINISTRATOR role (ADR 0038). */
    OWN_ACCOUNT(409),
    /** The assistant refused a message before any model saw it: a prompt-injection pattern (ADR 0046). */
    ASSISTANT_INPUT_REFUSED(422),
    /** Too many assistant messages of the user in the current minute; the response carries Retry-After (ADR 0046). */
    ASSISTANT_RATE_LIMITED(429),
    /** The user's daily token budget of the assistant is spent; Retry-After gives the seconds to midnight UTC. */
    ASSISTANT_BUDGET_EXCEEDED(429),
    /** No model answered: the primary failed after one retry and the fallback failed or is not configured. */
    ASSISTANT_UNAVAILABLE(503),
    /** GitHub did not answer, or no secret to encrypt a token is configured (ADR 0092). */
    GITHUB_UNAVAILABLE(503),
    /** Unexpected server error; the response carries a reference for the logs. */
    INTERNAL(500);

    private final int httpStatus;

    ErrorCode(int httpStatus) {
        this.httpStatus = httpStatus;
    }

    /** HTTP status of a response with this code. */
    public int httpStatus() {
        return httpStatus;
    }
}
