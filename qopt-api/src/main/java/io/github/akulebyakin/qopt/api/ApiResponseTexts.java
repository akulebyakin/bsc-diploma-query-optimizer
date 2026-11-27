package io.github.akulebyakin.qopt.api;

/**
 * Descriptions of the shared responses of {@code docs/api/openapi.yaml} ({@code components/responses}), so that the
 * generated document matches the contract word for word (ADR 0021, {@code OpenApiContractIT}).
 */
public final class ApiResponseTexts {

    /** {@code components/responses/Unauthorized}. */
    public static final String UNAUTHORIZED =
            "Not signed in or session ended (code `UNAUTHENTICATED`); the client opens SCR-01 with I-02";
    /** {@code components/responses/Forbidden}. */
    public static final String FORBIDDEN = "Role missing (code `FORBIDDEN`); the client shows SCR-14 ERR-17";
    /** {@code components/responses/NotFound}. */
    public static final String NOT_FOUND =
            "Unknown id or not in the user's projects (code `NOT_FOUND`); SCR-14 ERR-18";
    /** {@code components/responses/ValidationFailed}. */
    public static final String VALIDATION_FAILED =
            "Field errors in the body or the query parameters (code `VALIDATION_FAILED`)";
    /** {@code components/responses/MalformedRequest}: the body is not JSON at all. */
    public static final String MALFORMED_REQUEST = "Body is not JSON (code `MALFORMED_REQUEST`)";
    /** {@code components/responses/NotAcceptable}: Accept names no media type the operation produces. */
    public static final String NOT_ACCEPTABLE = "Accept header excludes the response media type (code `NOT_ACCEPTABLE`)";
    /** {@code components/responses/UnsupportedMediaType}: Content-Type of the body is not JSON. */
    public static final String UNSUPPORTED_MEDIA_TYPE =
            "Content-Type of the body is not application/json (code `UNSUPPORTED_MEDIA_TYPE`)";
    /** {@code components/responses/InternalError}: unexpected server error with a reference for the logs. */
    public static final String INTERNAL_ERROR = "Unexpected server error (code `INTERNAL`)";
    /** Media type of every error response (RFC 9457). */
    public static final String PROBLEM_JSON = "application/problem+json";
    /** Reference of the shared {@code Problem} schema. */
    public static final String PROBLEM_SCHEMA = "#/components/schemas/Problem";

    private ApiResponseTexts() {
    }
}
