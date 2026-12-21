package io.github.akulebyakin.qopt.api.agent.web;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import io.github.akulebyakin.qopt.api.agent.service.McpHeaders;
import io.github.akulebyakin.qopt.api.agent.service.McpReply;
import io.github.akulebyakin.qopt.api.agent.service.McpServer;
import io.github.akulebyakin.qopt.api.security.Action;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.swagger.v3.oas.annotations.Hidden;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The MCP endpoint for AI agents (ADR 0063): JSON-RPC over Streamable HTTP, stateless, authenticated only by an agent
 * key ({@code Authorization: Bearer qak_...}). Not a REST operation, so it is not in the OpenAPI contract;
 * {@code docs/agents/README.md} documents it. GET (a server-to-client stream) is not offered: 405.
 */
@Hidden
@RestController
@RequestMapping(ApiPaths.V1)
public class McpController {

    public static final String PATH = ApiPaths.V1 + "/mcp";

    private final McpServer server;

    public McpController(McpServer server) {
        this.server = server;
    }

    @Allowed(Action.VIEW)
    @PostMapping(path = "/mcp", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> post(@RequestBody(required = false) String body,
            @RequestHeader(name = "MCP-Protocol-Version", required = false) String protocolVersion,
            @RequestHeader(name = "Mcp-Method", required = false) String method,
            @RequestHeader(name = "Mcp-Name", required = false) String name, Authentication caller) {
        if (!(caller.getPrincipal() instanceof AgentPrincipal agent)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        McpReply reply = server.handle(body, new McpHeaders(protocolVersion, method, name), agent);
        if (reply.body() == null) {
            return ResponseEntity.status(reply.status()).build();
        }
        return ResponseEntity.status(reply.status()).contentType(MediaType.APPLICATION_JSON).body(reply.body());
    }

    @Allowed(Action.VIEW)
    @GetMapping(path = "/mcp")
    public ResponseEntity<Void> get() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).header(HttpHeaders.ALLOW, HttpMethod.POST.name())
                .build();
    }
}
