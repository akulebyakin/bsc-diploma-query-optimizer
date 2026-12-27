package io.github.akulebyakin.qopt.api.assistant.service.llm;

import io.github.akulebyakin.qopt.api.assistant.service.AssistantProperties;

/**
 * Makes the client of one configured model (ADR 0054). Production makes an {@link AnthropicClient} for
 * Anthropic's address and an {@link OpenAiCompatibleClient} for every other one (ADR 0096); tests replace the factory,
 * so no test calls a provider over the network.
 */
@FunctionalInterface
public interface LlmClientFactory {

    LlmClient create(AssistantProperties.Model settings);
}
