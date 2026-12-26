package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code AddPlannedFixRequest} (ADR 0091): a suggestion, or a problem that has only advice; exactly one. */
@Schema(name = "AddPlannedFixRequest")
public record AddPlannedFixRequest(
        @Schema(types = {"integer", "null"}, format = "int64") Long suggestionId,
        @Schema(types = {"integer", "null"}, format = "int64") Long problemId) {
}
