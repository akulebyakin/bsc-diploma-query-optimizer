package io.github.akulebyakin.qopt.api.assistant.service.tool;

/**
 * Scope of a tool call: the conversation's project (a tool never reads another project) and the problem the
 * conversation is pinned to, if any.
 */
public record ToolContext(long projectId, Long pinnedProblemId) {
}
