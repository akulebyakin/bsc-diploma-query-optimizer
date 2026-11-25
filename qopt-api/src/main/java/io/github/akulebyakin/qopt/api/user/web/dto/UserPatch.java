package io.github.akulebyakin.qopt.api.user.web.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertFalse;
import jakarta.validation.constraints.NotNull;

/**
 * Schema {@code UserPatch}: the only change allowed is {@code active} set to false (ADR 0021). Other members are
 * collected in {@code otherMembers} and refused by the controller ({@code additionalProperties: false}), so a typo is
 * not silently ignored; the service's JSON settings ignore unknown members everywhere else.
 */
@Schema(name = "UserPatch", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
public record UserPatch(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = "boolean", _const = "false")
        @NotNull @AssertFalse Boolean active,
        @Schema(hidden = true) @JsonAnySetter Map<String, Object> otherMembers) {

    public UserPatch {
        otherMembers = otherMembers == null ? Map.of() : Map.copyOf(otherMembers);
    }
}
