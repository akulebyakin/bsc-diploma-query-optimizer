package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Schema {@code ApplicationUrlRequest} (ADR 0107): where the application runs; null forgets it. */
@Schema(name = "ApplicationUrlRequest")
public record ApplicationUrlRequest(
        @Schema(types = {"string", "null"}, format = "uri") @Size(max = 300)
        @Pattern(regexp = "https?://\\S+") String applicationUrl) {
}
