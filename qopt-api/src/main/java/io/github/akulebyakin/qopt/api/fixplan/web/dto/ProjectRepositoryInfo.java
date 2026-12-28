package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ProjectRepository} (ADR 0092): the GitHub repository of a project, never its token. */
@Schema(name = "ProjectRepository")
public record ProjectRepositoryInfo(
        @Schema(types = {"string", "null"}, description = "owner/name; null when not connected") String repository,
        @Schema(types = {"string", "null"}) String baseBranch,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean workflowFound,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canBeConnected,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean appRegistered,
        @Schema(types = {"string", "null"}, format = "uri") String workflowPullRequestUrl) {
}
