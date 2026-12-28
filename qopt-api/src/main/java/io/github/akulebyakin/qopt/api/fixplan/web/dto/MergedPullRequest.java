package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code MergedPullRequest} (ADR 0107): the pull request that brought a fix into the code. */
@Schema(name = "MergedPullRequest")
public record MergedPullRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int number,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "uri") String url) {
}
