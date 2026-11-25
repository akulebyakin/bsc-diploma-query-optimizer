package io.github.akulebyakin.qopt.api.verification.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code PageInfo}: position of a returned page in the whole list. */
@Schema(name = "PageInfo", description = "Position of a returned page in the whole list")
public record PageInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int number,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "1", maximum = "200") int size,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long totalElements,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int totalPages) {
}
