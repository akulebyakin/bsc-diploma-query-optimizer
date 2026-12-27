package io.github.akulebyakin.qopt.api.assistant.service.llm;

import java.util.List;

/**
 * A chat model with tool calling (ADR 0046). The counterpart of the worker's {@code AssistantClient} (ADR 0027) for a
 * conversation: the same rule holds that implementations never get bind values or data rows, because nothing that
 * builds their messages has any (masked SQL and catalog facts only). Production uses
 * {@link AnthropicClient} and {@link OpenAiCompatibleClient}; test doubles live under {@code src/test} only.
 */
public interface LlmClient {

    /** Configured model id, used in metrics and in {@code sources.model} when the provider reports none. */
    String model();

    /**
     * One request.
     *
     * @param tools tools the model may call; empty = the model must answer in text
     * @throws LlmException when the provider gives no usable completion
     */
    Completion complete(List<ChatMessage> messages, List<ToolSpec> tools);

    /**
     * One request that has to be answered in text.
     *
     * @param tools tools offered earlier in the conversation; the model may not call them now
     * @throws LlmException when the provider gives no usable completion
     */
    default Completion answer(List<ChatMessage> messages, List<ToolSpec> tools) {
        return complete(messages, List.of());
    }
}
