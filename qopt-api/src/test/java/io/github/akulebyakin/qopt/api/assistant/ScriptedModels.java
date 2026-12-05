package io.github.akulebyakin.qopt.api.assistant;

import java.util.Optional;

import io.github.akulebyakin.qopt.api.assistant.service.AssistantMetrics;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ModelRouter;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Replaces the provider of the assistant in an integration test by two {@link ScriptedLlmClient}s, so that no test
 * calls a model over the network. {@link #PRIMARY} can be made to fail to exercise the fallback.
 */
@TestConfiguration(proxyBeanMethods = false)
public class ScriptedModels {

    public static final ScriptedLlmClient PRIMARY = ScriptedLlmClient.reading("scripted-primary");
    public static final ScriptedLlmClient FALLBACK = ScriptedLlmClient.reading("scripted-fallback");

    /** Properties that turn the assistant on for a test context. */
    public static final String[] PROPERTIES = {
            "qopt.assistant.chat.enabled=true",
            "qopt.assistant.chat.primary.base-url=http://127.0.0.1:9/v1",
            "qopt.assistant.chat.primary.model=scripted-primary",
            "qopt.assistant.chat.primary.input-usd-per-million=0.25",
            "qopt.assistant.chat.primary.output-usd-per-million=2.0",
            "qopt.assistant.chat.fallback.base-url=http://127.0.0.1:9/v1",
            "qopt.assistant.chat.fallback.model=scripted-fallback"};

    @Bean
    @Primary
    ModelRouter scriptedModelRouter(AssistantMetrics metrics) {
        return new ModelRouter(PRIMARY, Optional.of(FALLBACK), metrics);
    }
}
