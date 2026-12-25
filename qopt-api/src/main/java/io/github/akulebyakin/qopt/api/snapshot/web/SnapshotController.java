package io.github.akulebyakin.qopt.api.snapshot.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.snapshot.service.SnapshotService;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.AddSnapshotRequest;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.Snapshot;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.SnapshotList;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Operations {@code listSnapshots} and {@code addSnapshot} of {@code docs/api/openapi.yaml} (SCR-12, ADR 0010). */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "snapshots")
public class SnapshotController {

    private final SnapshotService snapshots;

    public SnapshotController(SnapshotService snapshots) {
        this.snapshots = snapshots;
    }

    @Operation(operationId = "listSnapshots", summary = "Database copies (SCR-12)")
    @ApiResponse(responseCode = "200", description = "Database copies", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = SnapshotList.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/snapshots", produces = MediaType.APPLICATION_JSON_VALUE)
    public SnapshotList listSnapshots(@Parameter(required = true) @PathVariable long projectId,
            @Parameter(hidden = true) Authentication authentication) {
        return SnapshotMapper.toList(snapshots.list(projectId, Action.ADD_SNAPSHOT.allows(
                authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList())));
    }

    @Operation(operationId = "addSnapshot", summary = "Register a pg_dump file from the server folder (DBA; ADR 0010)")
    @ApiResponse(responseCode = "201", description = "Registered", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Snapshot.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409", description = "Same file already registered (code `SNAPSHOT_EXISTS`, ERR-14)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422",
            description = "Not found in the folder (V-16), not a custom-format dump (V-12), unsupported version (ERR-15)",
            content = @Content(mediaType = ApiResponseTexts.PROBLEM_JSON,
                    schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ADD_SNAPSHOT)
    @PostMapping(path = "/projects/{projectId}/snapshots", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Snapshot> addSnapshot(@Parameter(required = true) @PathVariable long projectId,
            @Valid @RequestBody AddSnapshotRequest request) {
        Snapshot snapshot = SnapshotMapper.toSnapshot(snapshots.add(projectId, request.fileName()));
        // no Location header: the contract has no operation that reads a single copy
        return ResponseEntity.status(HttpStatus.CREATED).body(snapshot);
    }
}
