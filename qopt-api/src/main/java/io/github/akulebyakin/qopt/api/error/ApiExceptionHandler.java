package io.github.akulebyakin.qopt.api.error;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.error.ProblemFactory.FieldErrorItem;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;

/**
 * The single error handler of the API (ADR 0021): every error leaves as {@code application/problem+json} (RFC 9457)
 * with a stable {@code code} and a {@code reference} (short trace ID).
 * <ul>
 *   <li>{@link ApiException}: status and code from its {@link ErrorCode}, plus the contract's extra members;</li>
 *   <li>Bean Validation on bodies, path and query parameters, missing or malformed parameters and unreadable bodies:
 *       422 {@code VALIDATION_FAILED} with {@code fieldErrors} ({@link FieldErrorCode});</li>
 *   <li>other Spring MVC errors keep the status Spring chose (404, 405, 406, 415, ...) with the code of
 *       {@link ProblemFactory#codeForStatus(int)};</li>
 *   <li>access denied inside a controller (method security, B7): 403 {@code FORBIDDEN}; missing authentication: 401
 *       {@code UNAUTHENTICATED};</li>
 *   <li>anything else: 500 {@code INTERNAL}, logged with the stack trace, without exception text in the response.
 *       Data integrity violations are translated to domain codes in the services and must not reach this point.</li>
 * </ul>
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    /** Problem member with seconds to wait (429 of the assistant, ADR 0046), also sent as {@code Retry-After}. */
    public static final String RETRY_AFTER = "retryAfterSeconds";

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private final ProblemFactory problems;

    public ApiExceptionHandler(ProblemFactory problems) {
        this.problems = problems;
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> handleApiException(ApiException ex) {
        ProblemDetail problem = problems.create(ex.code(), ex.getMessage());
        ex.properties().forEach(problem::setProperty);
        if (ex.code() == ErrorCode.INTERNAL) {
            LOG.error("Internal error, reference {}", reference(problem), ex);
        }
        ResponseEntity.BodyBuilder response = ResponseEntity.status(problem.getStatus());
        if (ex.properties().get(RETRY_AFTER) instanceof Number seconds) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(seconds.longValue()));
        }
        return response.body(problem);
    }

    /** Violations of {@code @Validated} beans outside the controller signature (e.g. services). */
    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<Object> handleConstraintViolation(ConstraintViolationException ex) {
        List<FieldErrorItem> errors = new ArrayList<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            errors.add(new FieldErrorItem(leafName(violation.getPropertyPath()), FieldErrorCode.of(violation)));
        }
        return withoutHeaders(problems.validationFailed(errors));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex) {
        ProblemDetail problem = problems.create(ErrorCode.FORBIDDEN, null);
        return ResponseEntity.status(problem.getStatus()).body(problem);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex) {
        ProblemDetail problem = problems.create(ErrorCode.UNAUTHENTICATED, null);
        return ResponseEntity.status(problem.getStatus()).body(problem);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        ProblemDetail problem = problems.create(ErrorCode.INTERNAL, null);
        LOG.error("Unhandled exception, reference {}", reference(problem), ex);
        return ResponseEntity.status(problem.getStatus()).body(problem);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorItem> errors = new ArrayList<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.add(new FieldErrorItem(error.getField(), codeOf(error)));
        }
        if (!ex.getBindingResult().getGlobalErrors().isEmpty() && errors.isEmpty()) {
            // class-level constraints have no field; reported without fieldErrors
            return withoutHeaders(problems.validationFailed(List.of()));
        }
        return withoutHeaders(problems.validationFailed(errors));
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorItem> errors = new ArrayList<>();
        for (ParameterValidationResult result : ex.getParameterValidationResults()) {
            String parameter = parameterName(result.getMethodParameter());
            for (MessageSourceResolvable error : result.getResolvableErrors()) {
                String field = error instanceof FieldError fieldError ? fieldError.getField() : parameter;
                ConstraintViolation<?> violation = unwrap(result, error);
                errors.add(new FieldErrorItem(field, violation == null ? FieldErrorCode.FORMAT
                        : FieldErrorCode.of(violation)));
            }
        }
        return withoutHeaders(problems.validationFailed(errors));
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(MissingServletRequestParameterException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return withoutHeaders(problems.validationFailed(
                List.of(new FieldErrorItem(ex.getParameterName(), FieldErrorCode.REQUIRED))));
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        String field = ex instanceof MethodArgumentTypeMismatchException m ? m.getName() : ex.getPropertyName();
        List<FieldErrorItem> errors = field == null ? List.of() : List.of(new FieldErrorItem(field, FieldErrorCode.FORMAT));
        return withoutHeaders(problems.validationFailed(errors));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String path = ex.getCause() instanceof JacksonException jackson ? jsonPath(jackson) : "";
        if (path.isEmpty()) {
            // the body is not JSON at all: a client error in the request syntax (400), not a field validation (422)
            return withoutHeaders(problems.create(ErrorCode.MALFORMED_REQUEST, null));
        }
        return withoutHeaders(problems.validationFailed(List.of(new FieldErrorItem(path, FieldErrorCode.FORMAT))));
    }

    /** Every other Spring MVC error: keep Spring's status, add code and reference, never leak 5xx details. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        ProblemDetail problem = body instanceof ProblemDetail detail ? detail
                : ProblemDetail.forStatus(statusCode);
        ErrorCode code = ProblemFactory.codeForStatus(statusCode.value());
        if (statusCode.is5xxServerError()) {
            problem.setDetail(null);
        }
        problems.decorate(problem, code);
        if (statusCode.is5xxServerError()) {
            LOG.error("Server error {}, reference {}", statusCode.value(),
                    reference(problem), ex);
        }
        return createResponseEntity(problem, headers, statusCode, request);
    }

    private static ResponseEntity<Object> withoutHeaders(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus()).body(problem);
    }

    private static FieldErrorCode codeOf(FieldError error) {
        if (error.contains(ConstraintViolation.class)) {
            return FieldErrorCode.of(error.unwrap(ConstraintViolation.class));
        }
        // binding failure (e.g. a number field with text) or a validator without Bean Validation metadata
        return error.isBindingFailure() ? FieldErrorCode.FORMAT : FieldErrorCode.REQUIRED;
    }

    private static ConstraintViolation<?> unwrap(ParameterValidationResult result, MessageSourceResolvable error) {
        try {
            return result.unwrap(error, ConstraintViolation.class);
        } catch (IllegalArgumentException notAViolation) {
            return null;
        }
    }

    /** Name of a controller parameter as the client sends it (annotation name first, then the Java name). */
    static String parameterName(MethodParameter parameter) {
        RequestParam requestParam = parameter.getParameterAnnotation(RequestParam.class);
        if (requestParam != null) {
            return firstNonEmpty(requestParam.name(), requestParam.value(), parameter.getParameterName());
        }
        PathVariable pathVariable = parameter.getParameterAnnotation(PathVariable.class);
        if (pathVariable != null) {
            return firstNonEmpty(pathVariable.name(), pathVariable.value(), parameter.getParameterName());
        }
        RequestHeader requestHeader = parameter.getParameterAnnotation(RequestHeader.class);
        if (requestHeader != null) {
            return firstNonEmpty(requestHeader.name(), requestHeader.value(), parameter.getParameterName());
        }
        return parameter.getParameterName();
    }

    private static String firstNonEmpty(String first, String second, String fallback) {
        if (!first.isEmpty()) {
            return first;
        }
        return second.isEmpty() ? fallback : second;
    }

    /** Last node of a violation path ({@code register.request.name -> name}). */
    private static String leafName(Path path) {
        String leaf = null;
        for (Path.Node node : path) {
            leaf = node.getName();
        }
        return leaf == null ? path.toString() : leaf;
    }

    /** JSON path of a Jackson error as {@code a.b[0].c}; empty when the error has no path (syntax error). */
    static String jsonPath(JacksonException ex) {
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference reference : ex.getPath()) {
            if (reference.getPropertyName() != null) {
                if (!path.isEmpty()) {
                    path.append('.');
                }
                path.append(reference.getPropertyName());
            } else if (reference.getIndex() >= 0) {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.toString();
    }

    /** The reference that ProblemFactory put on the problem, for the log line; null when it has none. */
    private static Object reference(ProblemDetail problem) {
        Map<String, Object> properties = problem.getProperties();
        return properties == null ? null : properties.get(ProblemFactory.REFERENCE);
    }
}
