package io.github.akulebyakin.qopt.api.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import io.github.akulebyakin.qopt.api.assistant.service.llm.AnthropicClient;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmClient;
import io.github.akulebyakin.qopt.api.assistant.service.llm.OpenAiCompatibleClient;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AssistantClientsTest {

    @Test
    void onlyAnthropicsOwnAddressIsAskedThroughTheMessagesApi() {
        assertThat(client("https://api.anthropic.com/v1")).isInstanceOf(AnthropicClient.class);
        assertThat(client("https://api.anthropic.com/v1/")).isInstanceOf(AnthropicClient.class);
        assertThat(client("https://api.openai.com/v1")).isInstanceOf(OpenAiCompatibleClient.class);
        assertThat(client("https://litellm.example/v1")).isInstanceOf(OpenAiCompatibleClient.class);
    }

    private static LlmClient client(String baseUrl) {
        return new AssistantConfiguration().assistantClients(JsonMapper.builder().build()).create(
                new AssistantProperties.Model(baseUrl, "m", "k", Duration.ofSeconds(1), 0, 0, null, 10));
    }
}
