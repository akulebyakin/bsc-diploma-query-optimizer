package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.api.fixplan.service.PullRequestChecks;
import io.github.akulebyakin.qopt.api.fixplan.service.PullRequestFailure;
import io.github.akulebyakin.qopt.api.fixplan.service.PullRequestStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code PullRequest} (ADR 0092): the newest change started with "Create pull request". */
@Schema(name = "PullRequest")
public record PullRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) PullRequestStatus status,
        @Schema(ref = "#/components/schemas/NullablePullRequestFailure") PullRequestFailure failure,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) PullRequestChecks checks,
        @Schema(types = {"integer", "null"}, format = "int32") Integer number,
        @Schema(types = {"string", "null"}, format = "uri", description = "The pull request, or the workflow run "
                + "before there is one") String url,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant startedAt,
        @Schema(types = {"string", "null"}, description = "Masked name; null = the account was deleted")
        String startedBy,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Long> fixIds) {

    public PullRequest {
        fixIds = List.copyOf(fixIds);
    }
}
