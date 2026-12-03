package io.github.akulebyakin.qopt.api.live.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.live.service.LiveIngestService;
import io.github.akulebyakin.qopt.api.live.web.dto.LiveIngest;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Operations {@code getLiveIngest} and {@code streamLiveIngest} of {@code docs/api/openapi.yaml}: live ingest
 * telemetry of a project (counts, last batch time, one- and five-minute windows), as a snapshot and as a Server-Sent
 * Events stream (SCR-04). Same roles and authentication as {@code getConnection}: the browser's session cookie
 * (EventSource cannot set headers) or a bearer token of a script.
 */
@RestController
@RequestMapping(ApiPaths.V1)
@Tag(name = "projects")
public class LiveIngestController {

    static final String EVENT_STREAM = MediaType.TEXT_EVENT_STREAM_VALUE;

    private final LiveIngestService live;
    private final LiveStreams streams;

    public LiveIngestController(LiveIngestService live, LiveStreams streams) {
        this.live = live;
        this.streams = streams;
    }

    @Operation(operationId = "getLiveIngest", summary = "Live ingest telemetry of a project")
    @ApiResponse(responseCode = "200", description = "Telemetry", content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = LiveIngest.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/live", produces = MediaType.APPLICATION_JSON_VALUE)
    public LiveIngest getLiveIngest(@Parameter(required = true) @PathVariable long projectId) {
        return LiveMapper.toDto(live.snapshot(projectId));
    }

    @Operation(operationId = "streamLiveIngest", summary = "Stream of live ingest telemetry (Server-Sent Events)")
    @ApiResponse(responseCode = "200", description = "Event stream", content = @Content(
            mediaType = EVENT_STREAM, schema = @Schema(implementation = LiveIngest.class)))
    @ApiResponse(responseCode = "401", description = ApiResponseTexts.UNAUTHORIZED, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @ApiResponse(responseCode = "404", description = ApiResponseTexts.NOT_FOUND, content = @Content(
            mediaType = ApiResponseTexts.PROBLEM_JSON, schema = @Schema(ref = ApiResponseTexts.PROBLEM_SCHEMA)))
    @Allowed(Action.VIEW)
    @GetMapping(path = "/projects/{projectId}/live/stream", produces = EVENT_STREAM)
    public SseEmitter streamLiveIngest(@Parameter(required = true) @PathVariable long projectId,
            HttpServletResponse response) {
        SseEmitter emitter = streams.open(projectId);
        // no caching, and a hint to buffering proxies (nginx honours it; Traefik streams text/event-stream as is)
        response.setHeader("Cache-Control", "no-cache, no-store");
        response.setHeader("X-Accel-Buffering", "no");
        return emitter;
    }
}
