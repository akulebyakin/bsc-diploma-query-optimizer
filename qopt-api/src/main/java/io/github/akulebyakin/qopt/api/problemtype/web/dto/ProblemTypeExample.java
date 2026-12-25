package io.github.akulebyakin.qopt.api.problemtype.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ProblemTypeExample}: one side of the example, before or after the fix. */
@Schema(name = "ProblemTypeExample")
public record ProblemTypeExample(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED))
        List<Integer> bars) {

    public ProblemTypeExample {
        bars = List.copyOf(bars);
    }
}
