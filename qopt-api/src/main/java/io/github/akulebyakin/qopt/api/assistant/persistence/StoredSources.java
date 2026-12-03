package io.github.akulebyakin.qopt.api.assistant.persistence;

import java.util.List;

/**
 * Where an answer came from: tools called (in order), ids of the platform objects they read, the model that answered,
 * whether it was the fallback, tokens of all model calls of the answer, wall time and the trace id.
 */
public record StoredSources(List<String> tools, List<String> refs, String model, boolean fallbackUsed,
        long inputTokens, long outputTokens, long latencyMs, String traceId) {

    public StoredSources {
        tools = tools == null ? List.of() : List.copyOf(tools);
        refs = refs == null ? List.of() : List.copyOf(refs);
    }
}
