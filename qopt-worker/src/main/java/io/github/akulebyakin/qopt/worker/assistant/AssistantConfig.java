package io.github.akulebyakin.qopt.worker.assistant;

import java.nio.file.Path;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisObserver;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.json.JsonMapper;

/**
 * Wires the assistant when {@code qopt.assistant.enabled=true} (off by default, ADR 0027): the provider
 * {@code recorded} and an {@link AnalysisObserver} that consults it after every stored analysis. A failure of the
 * assistant is logged and never fails the analysis, which is already committed.
 */
@Configuration
@EnableConfigurationProperties(AssistantProperties.class)
@ConditionalOnProperty(name = "qopt.assistant.enabled", havingValue = "true")
class AssistantConfig {

    private static final Logger log = LoggerFactory.getLogger(AssistantConfig.class);

    @Bean
    AssistantClient assistantClient(AssistantProperties properties, JsonMapper json) {
        String dir = properties.answersDir();
        return new RecordedAnswers(dir == null || dir.isBlank() ? null : Path.of(dir), json);
    }

    @Bean
    Assistant assistant(AssistantRepository answers, AssistantClient client, AssistantProperties properties,
                        JsonMapper json) {
        return new Assistant(answers, client, properties, json);
    }

    @Bean
    AnalysisObserver assistantAfterAnalysis(Assistant assistant) {
        return finished -> {
            try {
                assistant.consult(finished.projectId());
            } catch (RuntimeException e) {
                log.warn("Assistant failed for project={}: {}", finished.projectId(), e.getClass().getSimpleName());
            }
        };
    }
}
