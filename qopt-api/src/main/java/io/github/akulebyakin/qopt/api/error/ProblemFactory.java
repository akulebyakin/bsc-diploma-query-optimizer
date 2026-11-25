package io.github.akulebyakin.qopt.api.error;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.observability.TraceReferences;
import io.micrometer.tracing.Tracer;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/**
 * Builds the RFC 9457 Problem Details of the API (ADR 0021) with the members of the contract's {@code Problem}
 * schema: {@code status}, {@code title}, {@code code}, optional {@code detail}, {@code reference} and
 * {@code fieldErrors}. Used by {@link ApiExceptionHandler} and by the security entry points, so that every error of
 * the service has one shape.
 */
@Component
public class ProblemFactory {

    /** Member with the stable error code. */
    public static final String CODE = "code";
    /** Member with the short trace ID (e.g. {@code 7F3A-21C9}), the reference a user reports. */
    public static final String REFERENCE = "reference";
    /** Member with the field errors of {@code VALIDATION_FAILED}. */
    public static final String FIELD_ERRORS = "fieldErrors";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ObjectProvider<Tracer> tracer;

    public ProblemFactory(ObjectProvider<Tracer> tracer) {
        this.tracer = tracer;
    }

    /** Problem with the HTTP status of the code. */
    public ProblemDetail create(ErrorCode code, String detail) {
        return create(HttpStatusCode.valueOf(code.httpStatus()), code, detail);
    }

    /** Problem with an explicit status (Spring MVC errors whose status has no code of its own). */
    public ProblemDetail create(HttpStatusCode status, ErrorCode code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        decorate(problem, code);
        return problem;
    }

    /** Adds {@code code}, {@code title} (if missing) and {@code reference} to a problem built by Spring MVC. */
    public ProblemDetail decorate(ProblemDetail problem, ErrorCode code) {
        if (problem.getTitle() == null) {
            HttpStatus status = HttpStatus.resolve(problem.getStatus());
            problem.setTitle(status == null ? null : status.getReasonPhrase());
        }
        problem.setProperty(CODE, code.name());
        problem.setProperty(REFERENCE, reference());
        return problem;
    }

    /** Problem {@code VALIDATION_FAILED} with its field errors. */
    public ProblemDetail validationFailed(List<FieldErrorItem> fieldErrors) {
        ProblemDetail problem = create(ErrorCode.VALIDATION_FAILED, null);
        if (!fieldErrors.isEmpty()) {
            problem.setProperty(FIELD_ERRORS, List.copyOf(fieldErrors));
        }
        return problem;
    }

    /**
     * Short reference of the current trace (ADR 0023). Without a trace (no tracer, no span) a random reference of the
     * same form is returned; the 500 handler logs it, so it still leads to the log line.
     */
    public String reference() {
        return TraceReferences.currentTraceId(tracer.getIfAvailable())
                .flatMap(TraceReferences::shortReference)
                .orElseGet(ProblemFactory::randomReference);
    }

    /** Error code of a status Spring MVC chose (400, 404, 405, 406, 415, ...); {@code VALIDATION_FAILED} for other 4xx. */
    public static ErrorCode codeForStatus(int status) {
        return switch (status) {
            case 400 -> ErrorCode.MALFORMED_REQUEST;
            case 401 -> ErrorCode.UNAUTHENTICATED;
            case 403 -> ErrorCode.FORBIDDEN;
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            case 406 -> ErrorCode.NOT_ACCEPTABLE;
            case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
            default -> status >= 500 ? ErrorCode.INTERNAL : ErrorCode.VALIDATION_FAILED;
        };
    }

    static String randomReference() {
        byte[] bytes = new byte[4];
        RANDOM.nextBytes(bytes);
        String hex = HexFormat.of().formatHex(bytes).toUpperCase(Locale.ROOT);
        return hex.substring(0, 4) + "-" + hex.substring(4);
    }

    /** One element of {@code fieldErrors}: the field (or query parameter) and its {@link FieldErrorCode}. */
    public record FieldErrorItem(String field, FieldErrorCode code) {
    }
}
