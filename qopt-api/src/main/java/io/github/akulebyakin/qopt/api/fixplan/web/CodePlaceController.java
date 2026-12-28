package io.github.akulebyakin.qopt.api.fixplan.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.fixplan.service.CodeLinkService;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.CodePlace;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Operation {@code getCodePlace} (ADR 0106), apart from {@code getProblem} because it may wait for GitHub. */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "problems")
public class CodePlaceController {

    private final CodeLinkService links;

    public CodePlaceController(CodeLinkService links) {
        this.links = links;
    }

    @Operation(operationId = "getCodePlace", summary = "Where the problem is in the connected repository")
    @ApiResponse(responseCode = "200", description = "The line and the link, each null when not known",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = CodePlace.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/problems/{problemId}/code-place", produces = MediaType.APPLICATION_JSON_VALUE)
    public CodePlace getCodePlace(@PathVariable long problemId) {
        CodeLinkService.CodePlace place = links.place(problemId);
        return new CodePlace(place.line(), place.url(), place.target() == null ? null : place.target().name());
    }
}
