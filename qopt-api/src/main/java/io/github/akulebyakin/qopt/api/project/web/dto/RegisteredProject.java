package io.github.akulebyakin.qopt.api.project.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code RegisteredProject}: the project, its plain access key (shown once) and the settings to paste. */
@Schema(name = "RegisteredProject")
public record RegisteredProject(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ProjectSummary project,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Plain access key, returned once and never stored") String accessKey,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> settings) {

    @Override
    public String toString() {
        return "RegisteredProject[project=" + project + ", accessKey=***]";
    }
}
