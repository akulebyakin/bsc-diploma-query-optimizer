package io.github.akulebyakin.qopt.api.problem.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Schema {@code WontFixRequest} of {@code docs/api/openapi.yaml} (V-23): why the team will not fix the problem. Spaces
 * around the reason do not count.
 */
@Schema(name = "WontFixRequest")
public record WontFixRequest(
        @NotNull @Size(min = 10, max = 500) @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason) {

    public WontFixRequest {
        reason = reason == null ? null : reason.strip();
    }
}
