package io.github.akulebyakin.qopt.api.agent.service;

/**
 * The MCP headers of a request (Streamable HTTP): {@code MCP-Protocol-Version}, {@code Mcp-Method} and
 * {@code Mcp-Name}; null when absent.
 */
public record McpHeaders(String protocolVersion, String method, String name) {
}
