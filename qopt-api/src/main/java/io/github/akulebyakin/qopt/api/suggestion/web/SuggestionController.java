package io.github.akulebyakin.qopt.api.suggestion.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.PageInfo;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.suggestion.service.DecisionCommand;
import io.github.akulebyakin.qopt.api.suggestion.service.DecisionService;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.DecisionRequest;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.Suggestion;
import io.github.akulebyakin.qopt.api.suggestion.web.dto.SuggestionList;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operations {@code listSuggestions} (SCR-10), {@code getSuggestion} and {@code decide} (SCR-09) of
 * {@code docs/api/openapi.yaml}. Every signed-in role may read suggestions; only a tech lead decides
 * ({@link Action#DECIDE}).
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "suggestions")
public class SuggestionController {


    private final SuggestionService suggestions;
    private final DecisionService decisions;

    public SuggestionController(SuggestionService suggestions, DecisionService decisions) {
        this.suggestions = suggestions;
        this.decisions = decisions;
    }

    @Operation(operationId = "listSuggestions", summary = "Suggestions (SCR-10)")
    @ApiResponse(responseCode = "200", description = "Suggestions",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SuggestionList.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/suggestions", produces = MediaType.APPLICATION_JSON_VALUE)
    public SuggestionList listSuggestions(
            @PathVariable long projectId,
            @Parameter(schema = @Schema(ref = "#/components/schemas/SuggestionStatus"))
            @RequestParam(required = false) RecommendationStatus status,
            @Parameter(schema = @Schema(ref = "#/components/schemas/SuggestionKind"))
            @RequestParam(required = false) RecommendationKind kind,
            @Parameter(schema = @Schema(ref = "#/components/schemas/Verdict"))
            @RequestParam(required = false) VerdictCode verdict,
            @Parameter(description = "Page number, from 0")
            @RequestParam(defaultValue = "0") @Min(0) @Max(PageInfo.MAX_PAGE) int page,
            @Parameter(description = "Items per page")
            @RequestParam(defaultValue = "50") @Min(1) @Max(PageInfo.MAX_SIZE) int size) {
        return SuggestionMapper.toList(suggestions.listSuggestions(projectId, status, kind, verdict, page, size));
    }

    @Operation(operationId = "getSuggestion", summary = "One suggestion with its history")
    @ApiResponse(responseCode = "200", description = "Suggestion",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = Suggestion.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/suggestions/{suggestionId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public Suggestion getSuggestion(@PathVariable long suggestionId) {
        return SuggestionMapper.toSuggestion(suggestions.getSuggestion(suggestionId));
    }

    @Operation(operationId = "decide", summary = "Accept, reject or reopen (SCR-09, TECH_LEAD)",
            description = """
                    `expectedStatus` is the status the client showed; when it differs from the stored status, nothing is
                    written and 409 `DECISION_CONFLICT` is returned (ERR-09). ACCEPT is allowed only for the verdict IMPROVES
                    (I-08); REJECT needs a reason of 10 to 500 characters (V-10, V-11).
                    """)
    @ApiResponse(responseCode = "200", description = "Stored; the history has a new row",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = Suggestion.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409", description = "Someone else decided meanwhile (code `DECISION_CONFLICT`)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.DECIDE)
    @PostMapping(path = "/suggestions/{suggestionId}/decision", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public Suggestion decide(@PathVariable long suggestionId, @Valid @RequestBody DecisionRequest request) {
        return SuggestionMapper.toSuggestion(decisions.decide(suggestionId,
                new DecisionCommand(request.decision(), request.reason(), request.expectedStatus())));
    }
}
