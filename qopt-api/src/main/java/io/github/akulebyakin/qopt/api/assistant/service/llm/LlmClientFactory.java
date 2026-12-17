package io.github.akulebyakin.qopt.api.assistant.service.llm;

import io.github.akulebyakin.qopt.api.assistant.service.AssistantProperties;

/**
 * Makes the client of one configured model (ADR 0053). Production makes an {@link OpenAiCompatibleClient}; tests
 * replace the factory, so no test calls a provider over the network.
 */
@FunctionalInterface
public interface LlmClientFactory {

    LlmClient create(AssistantProperties.Model settings);
}
