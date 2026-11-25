package io.github.akulebyakin.qopt.api.endpoint.web;

import java.util.List;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.endpoint.service.EndpointService;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Operation {@code listEndpoints} of {@code docs/api/openapi.yaml}: options of the Endpoint filter (SCR-05). */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "problems")
public class EndpointController {

    private final EndpointService endpoints;

    public EndpointController(EndpointService endpoints) {
        this.endpoints = endpoints;
    }

    @Operation(operationId = "listEndpoints", summary = "Endpoints with collected queries, for the Endpoint filter")
    @ApiResponse(responseCode = "200", description = "Endpoints, e.g. \"GET /owners\"", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, array = @ArraySchema(schema = @Schema(type = "string")),
            examples = @ExampleObject(value = "[\"GET /owners\", \"GET /owners/{ownerId}\", \"GET /vets.html\"]")))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/endpoints", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<String> listEndpoints(@Parameter(required = true) @PathVariable long projectId) {
        return endpoints.listEndpoints(projectId);
    }
}
