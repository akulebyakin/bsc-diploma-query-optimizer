package io.github.akulebyakin.qopt.api.verification.web.dto;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code Verification}: status and progress of a verification (SCR-08). */
@Schema(name = "Verification")
public record VerificationInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long suggestionId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String suggestionTitle,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long problemId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/VerificationStatus") VerificationStatus status,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant requestedAt,
        @Schema(types = {"string", "null"}, format = "date-time") Instant startedAt,
        @Schema(types = {"string", "null"}, format = "date-time") Instant finishedAt,
        @Schema(types = {"string", "null"}) String requestedBy,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int repetitions,
        @Schema(types = {"integer", "null"}) Integer queuePosition,
        @Schema(types = {"integer", "null"}, minimum = "1", maximum = "4") Integer step,
        @Schema(types = {"integer", "null"}) Integer run,
        @Schema(types = {"integer", "null"}) Integer secondsLeft,
        @Schema(types = {"string", "null"}) String failureReason,
        @Schema(ref = "#/components/schemas/NullableVerdict") VerdictCode verdict) {
}
