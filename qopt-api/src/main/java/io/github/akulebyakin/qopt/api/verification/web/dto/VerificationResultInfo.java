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
        @Schema(types = {"string", "null"}) String workload,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String snapshotName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/Verdict") VerdictCode verdict,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Geometric mean after / before") double ratio,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ciLower,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double ciUpper,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, defaultValue = "0.95") double neutralLower,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, defaultValue = "1.05") double neutralUpper,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double baselineCv,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, defaultValue = "0.1") double cvLimit,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VariantStatsInfo before,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VariantStatsInfo after,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<MeasurementInfo> measurements,
        @Schema(types = {"string", "null"}, deprecated = true) String planBefore,
        @Schema(types = {"string", "null"}, deprecated = true) String planAfter,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<PlanPairInfo> plans,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<QueryChangeInfo> queries,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ConditionsInfo conditions,
        @Schema(ref = "#/components/schemas/NullableRunSaving") RunSavingInfo saving) {

    public VerificationResultInfo {
        measurements = List.copyOf(measurements);
        plans = List.copyOf(plans);
        queries = List.copyOf(queries);
    }
}
