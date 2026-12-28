package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code GitHubAppManifest} (ADR 0102): the browser posts {@code manifest} to {@code url} as a form. */
@Schema(name = "GitHubAppManifest")
public record GitHubAppManifest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "uri") String url,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String manifest) {
}
