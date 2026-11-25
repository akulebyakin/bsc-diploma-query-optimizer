package io.github.akulebyakin.qopt.api.problem.web.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code NPlusOneEvidence} of {@code docs/api/openapi.yaml}: why an N+1 problem was reported. */
@Schema(name = "NPlusOneEvidence")
public record NPlusOneEvidence(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int repeated,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int queriesInRequest,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int threshold,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Integer affectedRequests,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "One entry per query of a typical request, true = repeated query"))
        List<Boolean> sequence) {

    public NPlusOneEvidence {
        sequence = List.copyOf(sequence);
    }
}
