package io.github.akulebyakin.qopt.api.project.web;

import java.net.URI;
import java.util.List;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.project.web.dto.ConnectionStatus;
import io.github.akulebyakin.qopt.api.project.web.dto.ProjectSummary;
import io.github.akulebyakin.qopt.api.project.web.dto.RegisterProjectRequest;
import io.github.akulebyakin.qopt.api.project.web.dto.RegisteredProject;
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
import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operations {@code listProjects}, {@code registerProject}, {@code getProject}, {@code getConnection} and
 * {@code createAccessKey} of {@code docs/api/openapi.yaml} (SCR-02 to SCR-04). Responses with a plain key are marked
 * {@code no-store}. The documented responses repeat the contract's texts ({@code OpenApiContractIT}).
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "projects")
public class ProjectController {

    /** Examples of the contract (compared by {@code OpenApiContractIT}); the key is not a real key. */
    static final String REGISTERED_EXAMPLE = """
            {"project": {"id": 3, "name": "Spring PetClinic", "queriesLast24h": 0, "openProblems": 0,
                         "registeredAt": "2026-11-24T09:12:00Z", "hasSnapshot": false, "connection": "WAITING",
                         "lastDataAt": null, "canManage": true},
             "accessKey": "qopt_EXAMPLE-NOT-A-REAL-KEY-3f9a",
             "settings": ["qopt.enabled=true", "qopt.token=<access key>", "qopt.collector-url=https://qopt.example.org",
                          "qopt.app-packages=org.springframework.samples.petclinic"]}
            """;
    static final String CONNECTION_EXAMPLE = """
            {"state": "LIVE", "waitingSince": "2026-11-24T09:12:00Z", "firstQueryAt": "2026-11-24T09:13:05Z",
             "queries": 1840, "endpoints": 6, "tokenHint": "3f9a", "tokenCreatedAt": "2026-11-24T09:12:00Z",
             "lastSeenAt": "2026-11-24T10:20:59Z", "lastDataAt": "2026-11-24T10:20:59Z", "rejectedRequests": 0,
             "replacedKeyHint": null}
            """;

    private final ProjectService projects;

    public ProjectController(ProjectService projects) {
        this.projects = projects;
    }

    @Operation(operationId = "listProjects", summary = "Projects the user may open (SCR-02)")
    @ApiResponse(responseCode = "200", description = "Projects", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            array = @ArraySchema(schema = @Schema(implementation = ProjectSummary.class))))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<ProjectSummary> listProjects() {
        return ProjectMapper.toSummaries(projects.listProjects());
    }

    @Operation(operationId = "registerProject",
            summary = "Register a project and get its access key once (SCR-03); the caller owns it")
    @ApiResponse(responseCode = "201",
            description = "Registered. The access key is in this response only; the platform keeps its SHA-256 digest.",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = RegisteredProject.class),
                    examples = @ExampleObject(value = REGISTERED_EXAMPLE)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409",
            description = "Name already used in any letter case (code `PROJECT_NAME_TAKEN`, ERR-03)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.REGISTER_PROJECT)
    @PostMapping(path = "/projects", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RegisteredProject> registerProject(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = RegisterProjectRequest.class),
                    examples = @ExampleObject(value = "{\"name\": \"Spring PetClinic\"}")))
            @Valid @RequestBody RegisterProjectRequest request) {
        RegisteredProject registered = ProjectMapper.toRegistered(projects.register(request.name()));
        return ResponseEntity.created(URI.create(ApiPaths.V1 + "/projects/" + registered.project().id()))
                .cacheControl(CacheControl.noStore())
                .body(registered);
    }

    @Operation(operationId = "getProject", summary = "One project")
    @ApiResponse(responseCode = "200", description = "Project", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ProjectSummary.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ProjectSummary getProject(@Parameter(required = true) @PathVariable long projectId) {
        return ProjectMapper.toSummary(projects.getProject(projectId));
    }

    @Operation(operationId = "getConnection", summary = "Connection status, polled every 5 seconds by SCR-04")
    @ApiResponse(responseCode = "200", description = "Status", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ConnectionStatus.class),
            examples = @ExampleObject(value = CONNECTION_EXAMPLE)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/connection", produces = MediaType.APPLICATION_JSON_VALUE)
    public ConnectionStatus getConnection(@Parameter(required = true) @PathVariable long projectId) {
        return ProjectMapper.toStatus(projects.connection(projectId));
    }

    @Operation(operationId = "createAccessKey",
            summary = "Replace the access key; the old one stops working at once (C-02; owner of the project or "
                    + "ADMINISTRATOR)")
    @ApiResponse(responseCode = "201", description = "New key, shown once", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RegisteredProject.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_PROJECT)
    @PostMapping(path = "/projects/{projectId}/access-key", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RegisteredProject> createAccessKey(@Parameter(required = true) @PathVariable long projectId) {
        RegisteredProject registered = ProjectMapper.toRegistered(projects.createAccessKey(projectId));
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(registered);
    }
}
