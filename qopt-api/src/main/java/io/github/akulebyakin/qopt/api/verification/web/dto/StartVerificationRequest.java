package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Schema {@code StartVerificationRequest} (SCR-07, V-07 to V-09). */
@Schema(name = "StartVerificationRequest")
public record StartVerificationRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull Long snapshotId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull String workloadId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Min(10) @Max(50) Integer repetitions,
        @Schema(types = {"integer", "null"}, format = "int64") Long scenarioVersionId) {
}
