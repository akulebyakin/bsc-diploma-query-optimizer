package io.github.akulebyakin.qopt.api.verification.web.dto;

import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code VerificationResult}: verdict, numbers and evidence of a finished verification (SCR-09). */
@Schema(name = "VerificationResult")
public record VerificationResultInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VerificationInfo verification,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) SuggestionInfo suggestion,
        String workload,
        String snapshotName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/Verdict") VerdictCode verdict,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Geometric mean after / before") double ratio,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ciLower,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ciUpper,
        @Schema(defaultValue = "0.95") double neutralLower,
        @Schema(defaultValue = "1.05") double neutralUpper,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double baselineCv,
        @Schema(defaultValue = "0.1") double cvLimit,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VariantStatsInfo before,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VariantStatsInfo after,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<MeasurementInfo> measurements,
        String planBefore,
        String planAfter,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ConditionsInfo conditions) {

    public VerificationResultInfo {
        measurements = List.copyOf(measurements);
    }
}
