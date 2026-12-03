package io.github.akulebyakin.qopt.api.assistant.service.llm;

/**
 * A tool offered to the model.
 *
 * @param parametersSchema JSON Schema of the arguments, as JSON text
 */
public record ToolSpec(String name, String description, String parametersSchema) {
}
