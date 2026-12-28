package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code GitHubSignIn} (ADR 0102). */
@Schema(name = "GitHubSignIn")
public record GitHubSignIn(@Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "uri") String url) {
}
