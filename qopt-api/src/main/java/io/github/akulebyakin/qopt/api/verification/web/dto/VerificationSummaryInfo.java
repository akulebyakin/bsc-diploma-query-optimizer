package io.github.akulebyakin.qopt.api.verification.web.dto;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code VerificationSummary}: a row of the verification list (SCR-11). */
@Schema(name = "VerificationSummary")
public record VerificationSummaryInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long suggestionId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String suggestionTitle,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/VerificationStatus") VerificationStatus status,
        @Schema(ref = "#/components/schemas/NullableVerdict") VerdictCode verdict,
        @Schema(types = {"string", "null"}) String requestedBy,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant requestedAt,
        @Schema(types = {"integer", "null"}) Long durationSeconds,
        @Schema(types = {"number", "null"}) Double beforeMedianMs,
        @Schema(types = {"number", "null"}) Double afterMedianMs,
        @Schema(types = {"number", "null"}) Double speedup) {
}
