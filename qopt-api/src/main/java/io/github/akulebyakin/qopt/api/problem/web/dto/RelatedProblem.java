package io.github.akulebyakin.qopt.api.problem.web.dto;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code RelatedProblem} of {@code docs/api/openapi.yaml}: another finding with the same cause (ADR 0085). */
@Schema(name = "RelatedProblem")
public record RelatedProblem(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/ProblemType")
        ProblemType type,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean likelyCause) {
}
