package io.github.akulebyakin.qopt.api;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

/**
 * Checks of query parameters whose contract values are not Java names ({@code 24h}, {@code share}). Done by hand rather
 * than with {@code @Pattern}, so that the generated document shows the contract's enum and not a pattern; a wrong value
 * gives 422 {@code VALIDATION_FAILED} with {@code FORMAT}, like a wrong enum value.
 */
public final class QueryValues {

    private QueryValues() {
    }

    /** The value if it is one of the allowed ones, otherwise a 422 for the parameter. */
    public static String oneOf(String parameter, String value, List<String> allowed) {
        if (!allowed.contains(value)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, null, Map.of(ProblemFactory.FIELD_ERRORS,
                    List.of(new ProblemFactory.FieldErrorItem(parameter, FieldErrorCode.FORMAT))));
        }
        return value;
    }

    /** Null for an empty or blank text (an empty filter field means "all"). */
    public static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
