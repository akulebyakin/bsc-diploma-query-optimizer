package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.util.List;

/**
 * What a tool returned.
 *
 * @param data JSON value sent to the model inside the tool-result envelope
 * @param refs ids of the platform objects read, e.g. {@code problem:12}, for {@code sources} of the answer
 */
public record ToolResult(Object data, List<String> refs) {

    public ToolResult {
        refs = List.copyOf(refs);
    }

    public static ToolResult error(String message) {
        return new ToolResult(java.util.Map.of("error", message), List.of());
    }
}
