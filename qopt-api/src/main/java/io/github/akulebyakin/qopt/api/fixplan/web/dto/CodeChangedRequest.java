package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Schema {@code CodeChangedRequest} (ADR 0091): fixes that are in the code now. */
@Schema(name = "CodeChangedRequest")
public record CodeChangedRequest(
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED), minItems = 1,
                maxItems = 100)
        @NotEmpty @Size(max = 100) List<@NotNull Long> suggestionIds) {
}
