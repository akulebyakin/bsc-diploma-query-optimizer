package io.github.akulebyakin.qopt.api;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code PageInfo}: position of a returned page in the whole list. */
@Schema(name = "PageInfo", description = "Position of a returned page in the whole list")
public record PageInfo(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int number,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "1", maximum = "200") int size,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long totalElements,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int totalPages) {

    /** Largest {@code size} a list operation accepts. */
    public static final int MAX_SIZE = 200;

    /**
     * Largest {@code page} a list operation accepts: the offset {@code page * size} of the SQL query must fit into an
     * {@code int} for every allowed size, so a larger page answers 422 {@code OUT_OF_RANGE} instead of overflowing.
     */
    public static final int MAX_PAGE = Integer.MAX_VALUE / MAX_SIZE;
}
