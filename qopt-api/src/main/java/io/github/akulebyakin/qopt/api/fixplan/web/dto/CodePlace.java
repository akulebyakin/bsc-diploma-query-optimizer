package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code CodePlace} of {@code docs/api/openapi.yaml} (ADR 0106). */
@Schema(name = "CodePlace")
public record CodePlace(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"integer", "null"}, minimum = "1")
        Integer line,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"}, format = "uri") String url,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Schema(allowableValues = {"LINE", "METHOD", "FILE"})
        String target) {
}
