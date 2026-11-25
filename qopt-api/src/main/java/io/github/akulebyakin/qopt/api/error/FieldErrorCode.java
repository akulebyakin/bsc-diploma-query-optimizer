package io.github.akulebyakin.qopt.api.error;

import java.lang.annotation.Annotation;
import java.lang.reflect.Array;
import java.util.Collection;
import java.util.Map;
import java.util.Set;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.metadata.ConstraintDescriptor;

/**
 * Codes of {@code Problem.fieldErrors[].code} in {@code docs/api/openapi.yaml} and the mapping from Bean Validation
 * constraints (implementation plan B6): {@code NotNull/NotBlank/NotEmpty -> REQUIRED}, {@code Size/Length max ->
 * TOO_LONG}, {@code Size/Length min -> TOO_SHORT}, {@code Pattern/Email -> FORMAT}, {@code Min/Max/Range} and the other
 * numeric and time bounds {@code -> OUT_OF_RANGE}. A constraint not listed is reported as {@code FORMAT}.
 */
public enum FieldErrorCode {
    REQUIRED, FORMAT, TOO_LONG, TOO_SHORT, OUT_OF_RANGE;

    private static final Set<String> REQUIRED_CONSTRAINTS = Set.of("NotNull", "NotBlank", "NotEmpty");
    private static final Set<String> LENGTH_CONSTRAINTS = Set.of("Size", "Length");
    private static final Set<String> RANGE_CONSTRAINTS = Set.of("Min", "Max", "Range", "DecimalMin", "DecimalMax",
            "Positive", "PositiveOrZero", "Negative", "NegativeOrZero", "Digits", "Past", "PastOrPresent", "Future",
            "FutureOrPresent");

    /** Code of a violated constraint, given the constraint's simple annotation name and the rejected value. */
    public static FieldErrorCode of(ConstraintViolation<?> violation) {
        ConstraintDescriptor<?> descriptor = violation.getConstraintDescriptor();
        Class<? extends Annotation> type = descriptor.getAnnotation().annotationType();
        return of(type.getSimpleName(), descriptor.getAttributes(), violation.getInvalidValue());
    }

    static FieldErrorCode of(String constraint, Map<String, Object> attributes, Object invalidValue) {
        if (REQUIRED_CONSTRAINTS.contains(constraint)) {
            return REQUIRED;
        }
        if (LENGTH_CONSTRAINTS.contains(constraint)) {
            Object min = attributes.get("min");
            int length = lengthOf(invalidValue);
            return min instanceof Number n && length >= 0 && length < n.intValue() ? TOO_SHORT : TOO_LONG;
        }
        if (RANGE_CONSTRAINTS.contains(constraint)) {
            return OUT_OF_RANGE;
        }
        return FORMAT;
    }

    /** Length of a string, collection, map or array; -1 for anything else. */
    private static int lengthOf(Object value) {
        if (value instanceof CharSequence s) {
            return s.length();
        }
        if (value instanceof Collection<?> c) {
            return c.size();
        }
        if (value instanceof Map<?, ?> m) {
            return m.size();
        }
        if (value != null && value.getClass().isArray()) {
            return Array.getLength(value);
        }
        return -1;
    }
}
