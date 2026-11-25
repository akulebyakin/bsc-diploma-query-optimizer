package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * Schema {@code VerificationPatch}: the only change allowed is the status {@code CANCELLED} (ADR 0021); another
 * status code is refused by the controller as a field error {@code FORMAT}.
 */
@Schema(name = "VerificationPatch", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
public record VerificationPatch(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, type = "string", allowableValues = "CANCELLED")
        @NotNull VerificationStatus status) {
}
