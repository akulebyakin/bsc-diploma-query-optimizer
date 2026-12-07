package io.github.akulebyakin.qopt.api.assistant.service.llm;

/**
 * A tool call the model asked for.
 *
 * @param id           the call's id, echoed in the tool result
 * @param name         tool name
 * @param arguments    JSON object text as the model wrote it (not trusted: the tool parses and checks it)
 * @param extraContent JSON text of the provider's {@code extra_content} of this call, or {@code null}. It is sent back
 *                     unchanged with the call: Gemini puts a thought signature there and refuses the next request
 *                     with HTTP 400 without it. It is never read, shown or stored beyond the turn. After a switch to
 *                     the fallback inside one turn the other provider receives it too.
 */
public record ToolCall(String id, String name, String arguments, String extraContent) {

    public ToolCall(String id, String name, String arguments) {
        this(id, name, arguments, null);
    }
}
