package io.github.akulebyakin.qopt.api.problemtype.web;

import java.util.List;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.problemtype.service.ProblemTypeCatalog;
import io.github.akulebyakin.qopt.api.problemtype.web.dto.ProblemTypeInfo;
import io.github.akulebyakin.qopt.api.security.OpenToGuests;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Operation {@code listProblemTypes}: the catalogue of everything the platform can find (ADR 0084). */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "problems")
public class ProblemTypeController {

    private final ProblemTypeCatalog catalog;

    public ProblemTypeController(ProblemTypeCatalog catalog) {
        this.catalog = catalog;
    }

    @SecurityRequirements
    @Operation(operationId = "listProblemTypes", summary = "Kinds of problems the platform can find")
    @ApiResponse(responseCode = "200", description = "Kinds of problems, grouped",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    array = @ArraySchema(schema = @Schema(implementation = ProblemTypeInfo.class))))
    @OpenToGuests
    @GetMapping(path = "/problem-types", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<ProblemTypeInfo> listProblemTypes() {
        return ProblemTypeMapper.toInfos(catalog.list());
    }
}
