package io.github.akulebyakin.qopt.api.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class FieldErrorCodeTest {

    @ParameterizedTest
    @CsvSource({
            "NotNull, REQUIRED", "NotBlank, REQUIRED", "NotEmpty, REQUIRED",
            "Pattern, FORMAT", "Email, FORMAT", "AssertTrue, FORMAT",
            "Min, OUT_OF_RANGE", "Max, OUT_OF_RANGE", "Range, OUT_OF_RANGE", "DecimalMax, OUT_OF_RANGE",
            "Positive, OUT_OF_RANGE", "PastOrPresent, OUT_OF_RANGE"})
    void constraintToCode(String constraint, FieldErrorCode expected) {
        assertThat(FieldErrorCode.of(constraint, Map.of(), null)).isEqualTo(expected);
    }

    @Test
    void sizeAndLengthDistinguishTheViolatedBound() {
        Map<String, Object> bounds = Map.of("min", 2, "max", 4);
        assertThat(FieldErrorCode.of("Size", bounds, "a")).isEqualTo(FieldErrorCode.TOO_SHORT);
        assertThat(FieldErrorCode.of("Size", bounds, "abcde")).isEqualTo(FieldErrorCode.TOO_LONG);
        assertThat(FieldErrorCode.of("Length", bounds, "")).isEqualTo(FieldErrorCode.TOO_SHORT);
        assertThat(FieldErrorCode.of("Size", bounds, List.of(1))).isEqualTo(FieldErrorCode.TOO_SHORT);
        assertThat(FieldErrorCode.of("Size", bounds, Map.of(1, 1, 2, 2, 3, 3, 4, 4, 5, 5)))
                .isEqualTo(FieldErrorCode.TOO_LONG);
        assertThat(FieldErrorCode.of("Size", bounds, new int[] {1})).isEqualTo(FieldErrorCode.TOO_SHORT);
        assertThat(FieldErrorCode.of("Size", bounds, 7)).isEqualTo(FieldErrorCode.TOO_LONG);
        assertThat(FieldErrorCode.of("Size", Map.of("max", 4), "abcde")).isEqualTo(FieldErrorCode.TOO_LONG);
    }

    @Test
    void codesAreTheContractCodes() {
        assertThat(FieldErrorCode.values()).extracting(Enum::name)
                .containsExactly("REQUIRED", "FORMAT", "TOO_LONG", "TOO_SHORT", "OUT_OF_RANGE");
    }
}
