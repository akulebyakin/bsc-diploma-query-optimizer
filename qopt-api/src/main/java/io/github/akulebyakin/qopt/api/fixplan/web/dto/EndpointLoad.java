package io.github.akulebyakin.qopt.api.fixplan.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Schema {@code EndpointLoad} (ADR 0091): recorded requests of an endpoint. */
@Schema(name = "EndpointLoad")
public record EndpointLoad(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long requests,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "All queries of one request")
        double queriesPerRequest,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Executions of the problem's query in one request")
        double problemQueriesPerRequest,
        @Schema(types = {"number", "null"}, description = "Time of one execution of that query, ms") Double problemQueryMs,
        @Schema(types = {"number", "null"},
                description = "Median time a run kept a connection, ms; only for a held connection") Double heldMedianMs,
        @Schema(types = {"number", "null"}, description = "Longest of these times, ms") Double heldMaxMs) {
}
