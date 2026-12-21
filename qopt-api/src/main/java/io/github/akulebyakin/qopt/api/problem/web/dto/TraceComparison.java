package io.github.akulebyakin.qopt.api.problem.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Schema {@code TraceComparison} of {@code docs/api/openapi.yaml}: the trace when the problem was first found and in
 * the newest later analysis that saw its endpoint (method T, ADR 0065).
 */
@Schema(name = "TraceComparison")
public record TraceComparison(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) TraceMeasure before,
        @JsonInclude(JsonInclude.Include.NON_NULL) TraceMeasure after,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(allowableValues = {"FEWER", "SAME", "MORE"}) String change) {
}
