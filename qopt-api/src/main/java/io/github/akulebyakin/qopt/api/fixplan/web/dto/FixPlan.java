package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code FixPlan} of {@code docs/api/openapi.yaml}: the fix plan of a project (ADR 0091). */
@Schema(name = "FixPlan")
public record FixPlan(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PlannedFix> fixes,
        @Schema(types = {"string", "null"}, description = "Text for an AI agent or a person that changes the code; "
                + "null when no fix waits for it") String instructions,
        @Schema(types = {"string", "null"}, description = "Connected GitHub repository, owner/name") String repository,
        @Schema(types = {"string", "null"}, format = "uri", description = "Where the application runs")
        String applicationUrl,
        @Schema(ref = "#/components/schemas/NullablePullRequest") PullRequest pullRequest) {

    public FixPlan {
        fixes = List.copyOf(fixes);
    }
}
