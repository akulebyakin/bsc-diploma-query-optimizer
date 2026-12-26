package io.github.akulebyakin.qopt.api.snapshot.web;

import java.io.InputStream;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.snapshot.service.SnapshotService;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.AddSnapshotRequest;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.CreateSnapshotUploadRequest;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.Snapshot;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.SnapshotList;
import io.github.akulebyakin.qopt.api.snapshot.web.dto.SnapshotUploadInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Database copies of {@code docs/api/openapi.yaml}: list, add, upload in parts, delete (SCR-12, ADR 0010, 0078). */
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

    @Operation(operationId = "addSnapshot", summary = "Register a pg_dump file from the server folder (ADR 0010)")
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

    @Operation(operationId = "deleteSnapshot", summary = "Delete a database copy (ADR 0078)")
    @ApiResponse(responseCode = "204", description = "Deleted", content = @Content)
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409", description = "A verification uses the copy (code `SNAPSHOT_IN_USE`)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ADD_SNAPSHOT)
    @DeleteMapping(path = "/projects/{projectId}/snapshots/{snapshotId}")
    public ResponseEntity<Void> deleteSnapshot(@Parameter(required = true) @PathVariable long projectId,
            @Parameter(required = true) @PathVariable long snapshotId) {
        snapshots.delete(projectId, snapshotId);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "createSnapshotUpload", summary = "Start or continue an upload (ADR 0078)")
    @ApiResponse(responseCode = "200", description = "The upload to send parts to", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = SnapshotUploadInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = "Field errors, too large or no space", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ADD_SNAPSHOT)
    @PostMapping(path = "/projects/{projectId}/snapshot-uploads", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public SnapshotUploadInfo createSnapshotUpload(@Parameter(required = true) @PathVariable long projectId,
            @Valid @RequestBody CreateSnapshotUploadRequest request) {
        return SnapshotMapper.toUpload(snapshots.startUpload(projectId, request.fileName(), request.sizeBytes(),
                request.lastModified()));
    }

    @Operation(operationId = "uploadSnapshotPart", summary = "Send the next part of an upload (ADR 0078)",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(
                    mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    schema = @Schema(type = "string", format = "binary"))))
    @ApiResponse(responseCode = "200", description = "Stored", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = SnapshotUploadInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409", description = "Not the next part (code `SNAPSHOT_UPLOAD_OFFSET`)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = "Part too long, not a dump, unsupported version or no space", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ADD_SNAPSHOT)
    @PutMapping(path = "/projects/{projectId}/snapshot-uploads/{uploadId}",
            consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public SnapshotUploadInfo uploadSnapshotPart(@Parameter(required = true) @PathVariable long projectId,
            @Parameter(required = true) @PathVariable UUID uploadId, @RequestParam @Min(0) long offset,
            @Parameter(hidden = true) InputStream body) {
        return SnapshotMapper.toUpload(snapshots.uploadPart(projectId, uploadId, offset, body));
    }

    @Operation(operationId = "completeSnapshotUpload", summary = "Check and register an uploaded file (ADR 0078)")
    @ApiResponse(responseCode = "201", description = "Registered", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Snapshot.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "409", description = "Bytes are missing, or the same file is already registered", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = "Not a custom-format dump (V-12) or unsupported version (ERR-15)", content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ADD_SNAPSHOT)
    @PostMapping(path = "/projects/{projectId}/snapshot-uploads/{uploadId}/complete",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Snapshot> completeSnapshotUpload(@Parameter(required = true) @PathVariable long projectId,
            @Parameter(required = true) @PathVariable UUID uploadId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(SnapshotMapper.toSnapshot(snapshots.completeUpload(projectId, uploadId)));
    }

    @Operation(operationId = "cancelSnapshotUpload", summary = "Remove an unfinished upload (ADR 0078)")
    @ApiResponse(responseCode = "204", description = "Removed", content = @Content)
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.ADD_SNAPSHOT)
    @DeleteMapping(path = "/projects/{projectId}/snapshot-uploads/{uploadId}")
    public ResponseEntity<Void> cancelSnapshotUpload(@Parameter(required = true) @PathVariable long projectId,
            @Parameter(required = true) @PathVariable UUID uploadId) {
        snapshots.cancelUpload(projectId, uploadId);
        return ResponseEntity.noContent().build();
    }
}
