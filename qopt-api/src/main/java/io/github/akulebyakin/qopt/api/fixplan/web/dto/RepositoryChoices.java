package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code RepositoryChoices} (ADR 0102). */
@Schema(name = "RepositoryChoices")
public record RepositoryChoices(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean signedIn,
        @Schema(types = {"string", "null"}, format = "uri") String installationUrl,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<RepositoryChoice> repositories) {

    public RepositoryChoices {
        repositories = List.copyOf(repositories);
    }

    /** Schema {@code RepositoryChoice}. */
    @Schema(name = "RepositoryChoice")
    public record RepositoryChoice(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String repository,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean privateRepository) {
    }
}
