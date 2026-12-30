package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.fixplan.service.FixStep;
import io.github.akulebyakin.qopt.api.fixplan.service.LiveCheck;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.SuggestionSummary;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code PlannedFix} (ADR 0091): one fix of the plan and what is left to do for it. */
@Schema(name = "PlannedFix")
public record PlannedFix(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long problemId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String problemTitle,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
        @Schema(description = "The suggestion; absent when the problem has only advice") SuggestionSummary suggestion,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) FixStep step,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The change in one line") String change,
        @Schema(types = {"string", "null"}) String endpoint,
        @Schema(types = {"string", "null"}) String placeInCode,
        @Schema(types = {"integer", "null"}, format = "int64") Long runningVerificationId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant addedAt,
        @Schema(types = {"string", "null"}, format = "date-time") Instant codeChangedAt,
        @Schema(types = {"string", "null"}, description = "Masked name; null when unknown") String codeChangedBy,
        @Schema(types = {"string", "null"}, format = "date-time") Instant restartedAt,
        @Schema(description = "The pull request that brought the fix; absent when the code was changed another way")
        MergedPullRequest mergedPullRequest,
        @Schema(types = {"string", "null"}, format = "date-time") Instant fixedAt,
        @Schema(types = {"string", "null"}, format = "date-time") Instant lostAt,
        @Schema(description = "Endpoint before the plan and after the change of the code; absent without requests")
        EndpointLoad before,
        EndpointLoad after,
        @Schema(description = "Endpoint since lostAt; absent while the fix works") EndpointLoad now,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LiveCheck.Result live,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long liveSeen,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long liveNeeded,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LiveCheck.Measure liveMeasure) {
}
