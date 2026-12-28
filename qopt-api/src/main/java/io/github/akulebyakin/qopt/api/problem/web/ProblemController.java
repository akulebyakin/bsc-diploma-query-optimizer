package io.github.akulebyakin.qopt.api.problem.web;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.PageInfo;
import io.github.akulebyakin.qopt.api.QueryValues;
import io.github.akulebyakin.qopt.api.problem.service.ProblemDetails;
import io.github.akulebyakin.qopt.api.problem.service.ProblemFilter;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.problem.service.WontFixService;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemDetail;
import io.github.akulebyakin.qopt.api.problem.web.dto.ProblemList;
import io.github.akulebyakin.qopt.api.problem.web.dto.WontFixRequest;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.api.suggestion.web.SuggestionMapper;
import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operations {@code listProblems} (SCR-05), {@code getProblem}, {@code markWontFix} and {@code clearWontFix} (SCR-06)
 * of {@code docs/api/openapi.yaml}. Every signed-in role may read problems ({@link Action#VIEW}); only a tech lead
 * decides that one will not be fixed ({@link Action#DECIDE}, ADR 0099).
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "problems")
public class ProblemController {

    private static final String WONT_FIX = "/problems/{problemId}/wont-fix";
    private static final Map<String, Duration> PERIODS = Map.of("24h", Duration.ofHours(24), "7d", Duration.ofDays(7),
            "30d", Duration.ofDays(30));

    private final ProblemService problems;
    private final SuggestionService suggestions;
    private final WontFixService wontFix;

    public ProblemController(ProblemService problems, SuggestionService suggestions, WontFixService wontFix) {
        this.problems = problems;
        this.wontFix = wontFix;
        this.suggestions = suggestions;
    }

    @Operation(operationId = "listProblems", summary = "Problems of the latest analysis (SCR-05)",
            description = "Filtering, search and sorting are also done by the client on the returned page (at most a "
                    + "few hundred rows per project in the MVP); the parameters let the server do it when lists grow.")
    @ApiResponse(responseCode = "200", description = "Problems",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ProblemList.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/problems", produces = MediaType.APPLICATION_JSON_VALUE)
    public ProblemList listProblems(
            @PathVariable long projectId,
            @RequestParam(required = false) String endpoint,
            @Parameter(schema = @Schema(ref = "#/components/schemas/ProblemType"))
            @RequestParam(required = false) ProblemType type,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"OPEN", "NOT_DETECTED", "WONT_FIX", "ALL"},
                    defaultValue = "OPEN"))
            @RequestParam(defaultValue = "OPEN") String status,
            @Parameter(schema = @Schema(ref = "#/components/schemas/Period"))
            @RequestParam(defaultValue = "24h") String period,
            @Parameter(description = "Search in title, place in code and query text")
            @RequestParam(required = false) String q,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"share", "calls"}, defaultValue = "share"))
            @RequestParam(defaultValue = "share") String sort,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"asc", "desc"}, defaultValue = "desc"))
            @RequestParam(defaultValue = "desc") String order,
            @Parameter(description = "Page number, from 0")
            @RequestParam(defaultValue = "0") @Min(0) @Max(PageInfo.MAX_PAGE) int page,
            @Parameter(description = "Items per page")
            @RequestParam(defaultValue = "50") @Min(1) @Max(PageInfo.MAX_SIZE) int size) {
        String statusValue = QueryValues.oneOf("status", status, List.of("OPEN", "NOT_DETECTED", "WONT_FIX", "ALL"));
        ProblemFilter filter = new ProblemFilter(QueryValues.blankToNull(endpoint), type,
                "ALL".equals(statusValue) ? null : ProblemStatus.valueOf(statusValue),
                PERIODS.get(QueryValues.oneOf("period", period, List.of("24h", "7d", "30d"))),
                QueryValues.blankToNull(q),
                "calls".equals(QueryValues.oneOf("sort", sort, List.of("share", "calls"))),
                "asc".equals(QueryValues.oneOf("order", order, List.of("asc", "desc"))), page, size);
        return ProblemMapper.toList(problems.listProblems(projectId, filter));
    }

    @Operation(operationId = "getProblem", summary = "Problem details with suggestions (SCR-06)")
    @ApiResponse(responseCode = "200", description = "Problem",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/problems/{problemId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ProblemDetail getProblem(@PathVariable long problemId) {
        return detail(problemId);
    }

    @Operation(operationId = "markWontFix", summary = "Mark a problem as \"Won't fix\" (SCR-06, TECH_LEAD)",
            description = "Needs a reason of 10 to 500 characters (V-23). A marked problem gets the new reason.")
    @ApiResponse(responseCode = "200", description = "The marked problem",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.DECIDE)
    @PutMapping(path = WONT_FIX, consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ProblemDetail markWontFix(@PathVariable long problemId, @Valid @RequestBody WontFixRequest request) {
        wontFix.mark(problemId, request.reason());
        return detail(problemId);
    }

    @Operation(operationId = "clearWontFix", summary = "Take \"Won't fix\" back (SCR-06, TECH_LEAD)",
            description = "The problem is open again, or no longer found, as the latest analysis says.")
    @ApiResponse(responseCode = "200", description = "The problem without the mark",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.DECIDE)
    @DeleteMapping(path = WONT_FIX, produces = MediaType.APPLICATION_JSON_VALUE)
    public ProblemDetail clearWontFix(@PathVariable long problemId) {
        wontFix.clear(problemId);
        return detail(problemId);
    }

    private ProblemDetail detail(long problemId) {
        ProblemDetails details = problems.getProblem(problemId);
        List<Long> topFindings = details.topQueries().stream().flatMap(q -> q.findings().stream())
                .map(ProblemDetails.RelatedProblem::id).distinct().toList();
        return ProblemMapper.toDetail(details,
                SuggestionMapper.toSuggestions(suggestions.suggestionsOfProblem(problemId)),
                // a transaction sets the user of the session first, so none is opened for nothing
                topFindings.isEmpty() ? List.of() : suggestions.suggestionsOfProblems(topFindings));
    }
}
