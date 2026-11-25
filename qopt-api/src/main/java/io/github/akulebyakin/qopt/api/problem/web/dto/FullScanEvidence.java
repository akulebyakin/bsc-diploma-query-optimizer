package io.github.akulebyakin.qopt.api.problem.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Schema {@code FullScanEvidence} of {@code docs/api/openapi.yaml}: the scanned table and the planner estimates. The
 * plan text is not stored with the detection, so {@code plan} is left out.
 */
@Schema(name = "FullScanEvidence")
public record FullScanEvidence(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String table,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double tableRows,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double planRows,
        @Schema(types = {"string", "null"}) String filter,
        @JsonInclude(JsonInclude.Include.NON_NULL) String plan) {
}
