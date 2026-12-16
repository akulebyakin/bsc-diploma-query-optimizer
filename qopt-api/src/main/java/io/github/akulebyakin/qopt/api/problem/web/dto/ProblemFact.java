package io.github.akulebyakin.qopt.api.problem.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ProblemFact} of {@code docs/api/openapi.yaml}: one fact of a check of the catalog (ADR 0050). */
@Schema(name = "ProblemFact")
public record ProblemFact(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Stable key, e.g. repeats_max") String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "English label") String label,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Value formatted by the worker (a number, an index name, a SQL fragment or advice text)")
        String value,
        @Schema(types = {"string", "null"},
                description = "Unit of the value, e.g. statements or rows; null when the value has none")
        String unit) {
}
