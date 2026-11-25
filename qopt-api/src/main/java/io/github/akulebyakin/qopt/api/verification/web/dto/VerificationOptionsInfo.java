package io.github.akulebyakin.qopt.api.verification.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code VerificationOptions}: prefilled values of the Verify form (SCR-07). */
@Schema(name = "VerificationOptions")
public record VerificationOptionsInfo(
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<Workload> workloads,
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<SnapshotInfo> snapshots,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, defaultValue = "10") int defaultRepetitions,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, defaultValue = "10") int minRepetitions,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, defaultValue = "50") int maxRepetitions) {

    public VerificationOptionsInfo {
        workloads = List.copyOf(workloads);
        snapshots = List.copyOf(snapshots);
    }
}
