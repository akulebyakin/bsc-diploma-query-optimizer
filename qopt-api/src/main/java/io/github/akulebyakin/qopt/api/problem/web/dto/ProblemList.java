package io.github.akulebyakin.qopt.api.problem.web.dto;

import java.util.List;

import io.github.akulebyakin.qopt.api.PageInfo;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code ProblemList} of {@code docs/api/openapi.yaml}: a page of problems with facts about the project. */
@Schema(name = "ProblemList")
public record ProblemList(
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<ProblemSummary> items,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "False = nothing collected yet (E-03)") boolean hasQueries,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "True = latest analysis had no database copy (I-03)") boolean fullScanSkipped,
        PageInfo page) {

    public ProblemList {
        items = List.copyOf(items);
    }
}
