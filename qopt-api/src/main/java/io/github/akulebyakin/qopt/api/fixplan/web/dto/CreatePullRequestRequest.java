package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Schema {@code CreatePullRequestRequest} (ADR 0092): fixes that Claude Code puts into the code. */
@Schema(name = "CreatePullRequestRequest")
public record CreatePullRequestRequest(
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED), minItems = 1,
                maxItems = 100)
        @NotNull @Size(min = 1, max = 100) List<@NotNull Long> fixIds) {
}
