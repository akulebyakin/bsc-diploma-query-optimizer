package io.github.akulebyakin.qopt.api.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.akulebyakin.qopt.api.assistant.service.AssistantMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class AssistantMetricsTest {

    @Test
    void startsWithoutConfiguredModelsWhileTheAssistantIsOff() {
        var registry = new SimpleMeterRegistry();
        new AssistantMetrics(registry, null, null, List.of("get_problem"));
        assertThat(registry.find("qopt.assistant.requests").tag("model", "none").counters()).isNotEmpty();
        assertThat(registry.find("qopt.assistant.tokens").counters()).isEmpty();
        assertThat(registry.find("qopt.assistant.rejected").counters()).hasSize(AssistantMetrics.REASONS.size());
    }

    @Test
    void preRegistersTheSeriesOfBothModels() {
        var registry = new SimpleMeterRegistry();
        new AssistantMetrics(registry, "primary-model", "fallback-model", List.of("get_problem"));
        assertThat(registry.find("qopt.assistant.tokens").tag("model", "fallback-model").counters()).hasSize(2);
        assertThat(registry.find("qopt.assistant.cost.usd").tag("model", "primary-model").counter()).isNotNull();
    }
}
