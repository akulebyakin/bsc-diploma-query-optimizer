package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Schema {@code AddWorkflowRequest} (ADR 0102): the runner by its labels. */
@Schema(name = "AddWorkflowRequest")
public record AddWorkflowRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull @Size(min = 1, max = 10)
        List<@NotNull @Size(max = 100) @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9_.-]*$") String> runnerLabels) {

    public AddWorkflowRequest {
        runnerLabels = runnerLabels == null ? null : java.util.Collections.unmodifiableList(runnerLabels);
    }
}
