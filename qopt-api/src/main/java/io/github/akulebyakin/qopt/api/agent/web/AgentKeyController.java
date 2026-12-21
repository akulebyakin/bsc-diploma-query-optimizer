package io.github.akulebyakin.qopt.api.agent.web;

import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.agent.service.AgentKeyService;
import io.github.akulebyakin.qopt.api.agent.service.AgentKeyView;
import io.github.akulebyakin.qopt.api.agent.service.NewAgentKey;
import io.github.akulebyakin.qopt.api.agent.web.dto.AgentKeyInfo;
import io.github.akulebyakin.qopt.api.agent.web.dto.CreateAgentKeyRequest;
import io.github.akulebyakin.qopt.api.agent.web.dto.CreatedAgentKey;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operations {@code listAgentKeys}, {@code createAgentKey} and {@code revokeAgentKey}: the signed-in user's keys for AI
 * agents (ADR 0063). The response with a plain key is marked {@code no-store}.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "session")
public class AgentKeyController {

    static final String PATH = "/profile/agent-keys";

    private final AgentKeyService keys;

    public AgentKeyController(AgentKeyService keys) {
        this.keys = keys;
    }

    @Operation(operationId = "listAgentKeys", summary = "The own agent keys")
    @ApiResponse(responseCode = "200", description = "Keys, newest first", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            array = @ArraySchema(schema = @Schema(implementation = AgentKeyInfo.class))))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_OWN_PROFILE)
    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    public List<AgentKeyInfo> listAgentKeys() {
        return keys.list().stream().map(AgentKeyController::toInfo).toList();
    }

    @Operation(operationId = "createAgentKey", summary = "Create an agent key")
    @ApiResponse(responseCode = "201", description = "Created; the key is shown once", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CreatedAgentKey.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_OWN_PROFILE)
    @PostMapping(path = PATH, consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CreatedAgentKey> createAgentKey(@Valid @RequestBody CreateAgentKeyRequest request) {
        NewAgentKey created = keys.create(request.name(), request.projectId(), request.scope());
        return ResponseEntity.created(URI.create(ApiPaths.V1 + PATH + "/" + created.key().id()))
                .cacheControl(CacheControl.noStore())
                .body(new CreatedAgentKey(toInfo(created.key()), created.agentKey()));
    }

    @Operation(operationId = "revokeAgentKey", summary = "Revoke an agent key")
    @ApiResponse(responseCode = "200", description = "Revoked", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = AgentKeyInfo.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "403", description = ApiResponseTexts.FORBIDDEN, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "422", description = ApiResponseTexts.VALIDATION_FAILED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.MANAGE_OWN_PROFILE)
    @DeleteMapping(path = PATH + "/{keyId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public AgentKeyInfo revokeAgentKey(@Parameter(description = "Id of the agent key") @PathVariable long keyId) {
        return toInfo(keys.revoke(keyId));
    }

    static AgentKeyInfo toInfo(AgentKeyView v) {
        return new AgentKeyInfo(v.id(), v.name(), v.projectId(), v.projectName(), v.scope(), v.hint(), v.status(),
                time(v.createdAt()), time(v.expiresAt()), time(v.lastUsedAt()), time(v.revokedAt()));
    }

    private static OffsetDateTime time(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
