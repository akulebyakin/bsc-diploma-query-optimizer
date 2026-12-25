package io.github.akulebyakin.qopt.api.problemtype.web.dto;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ProblemTypeInfo} of {@code docs/api/openapi.yaml}. */
@Schema(name = "ProblemTypeInfo")
public record ProblemTypeInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/ProblemType")
        ProblemType type,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String group,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String description,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ProblemTypeExample now,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ProblemTypeExample afterFix,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String foundWhen,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fix,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}) String fixCode,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fixCheck) {
}
