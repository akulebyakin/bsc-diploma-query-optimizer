package io.github.akulebyakin.qopt.api.verification.web.dto;

import java.util.List;

import io.github.akulebyakin.qopt.api.PageInfo;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code VerificationList}: one page of verifications, newest first. */
@Schema(name = "VerificationList")
public record VerificationList(
        @ArraySchema(arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED)) List<VerificationSummaryInfo> items,
        PageInfo page) {

    public VerificationList {
        items = List.copyOf(items);
    }
}
