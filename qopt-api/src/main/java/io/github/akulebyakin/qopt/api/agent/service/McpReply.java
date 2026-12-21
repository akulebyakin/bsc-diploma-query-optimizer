package io.github.akulebyakin.qopt.api.agent.service;

/**
 * The HTTP answer to one MCP message.
 *
 * @param body the JSON-RPC response, or null for 202 (a notification or a client response)
 */
public record McpReply(int status, String body) {

    static McpReply accepted() {
        return new McpReply(202, null);
    }
}
