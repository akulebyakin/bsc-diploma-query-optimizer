package io.github.akulebyakin.qopt.api.assistant.service;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.assistant.persistence.ConversationStore;
import io.github.akulebyakin.qopt.api.assistant.persistence.UsageCounters;
import io.github.akulebyakin.qopt.api.assistant.service.guard.InputGuard;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmClient;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ModelRouter;
import io.github.akulebyakin.qopt.api.assistant.service.llm.OpenAiCompatibleClient;
import io.github.akulebyakin.qopt.api.assistant.service.tool.AssistantTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.GetProblemTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.GetVerificationResultTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ListProblemsTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ListSuggestionsTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.SummarizePlanChangeTool;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.api.verification.service.VerificationService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Beans of the assistant (ADR 0046). The service, tools and guards always exist, so the operations are in the API
 * document whether the assistant is on or off; the {@link ModelRouter} exists only when
 * {@code qopt.assistant.chat.enabled=true}, and without it every assistant operation answers 404.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AssistantProperties.class)
public class AssistantConfiguration {

    @Bean
    ListProblemsTool assistantListProblems(ProblemService problems) {
        return new ListProblemsTool(problems);
    }

    @Bean
    GetProblemTool assistantGetProblem(ProblemService problems, SuggestionService suggestions) {
        return new GetProblemTool(problems, suggestions);
    }

    @Bean
    ListSuggestionsTool assistantListSuggestions(SuggestionService suggestions) {
        return new ListSuggestionsTool(suggestions);
    }

    @Bean
    GetVerificationResultTool assistantGetVerificationResult(VerificationService verifications,
            ProblemService problems, JsonMapper json) {
        return new GetVerificationResultTool(verifications, problems, json);
    }

    @Bean
    SummarizePlanChangeTool assistantSummarizePlanChange(VerificationService verifications, ProblemService problems,
            JsonMapper json) {
        return new SummarizePlanChangeTool(verifications, problems, json);
    }

    @Bean
    PromptLibrary assistantPrompts() {
        return new PromptLibrary();
    }

    @Bean
    InputGuard assistantInputGuard(AssistantProperties properties) {
        return new InputGuard(properties.maxMessageLength(), properties.injectionPatterns());
    }

    @Bean
    AssistantMetrics assistantMetrics(MeterRegistry registry, AssistantProperties properties,
            List<AssistantTool> tools) {
        return new AssistantMetrics(registry, model(properties.primary()), model(properties.fallback()),
                tools.stream().map(AssistantTool::name).toList());
    }

    @Bean
    UsageLimits assistantUsageLimits(UsageCounters counters, AssistantProperties properties, Clock clock) {
        return new UsageLimits(counters, properties, clock);
    }

    @Bean
    @ConditionalOnProperty(name = "qopt.assistant.chat.enabled", havingValue = "true")
    ModelRouter assistantModelRouter(AssistantProperties properties, JsonMapper json, AssistantMetrics metrics) {
        LlmClient primary = new OpenAiCompatibleClient(properties.primary(), json);
        Optional<LlmClient> fallback = properties.fallback().configured()
                ? Optional.of(new OpenAiCompatibleClient(properties.fallback(), json)) : Optional.empty();
        return new ModelRouter(primary, fallback, metrics);
    }

    @Bean
    @SuppressWarnings("java:S107")
    ConversationService conversationService(AssistantProperties properties, ConversationStore store,
            UsageLimits limits, InputGuard guard, PromptLibrary prompts, ObjectProvider<ModelRouter> router,
            List<AssistantTool> tools, AssistantMetrics metrics, ProblemService problems, CurrentUser currentUser,
            ObjectProvider<Tracer> tracer, JsonMapper json, Clock clock) {
        return new ConversationService(properties, store, limits, guard, prompts, router, tools, metrics, problems,
                currentUser, tracer, json, clock);
    }

    private static String model(AssistantProperties.Model model) {
        return model.configured() ? model.model() : null;
    }
}
