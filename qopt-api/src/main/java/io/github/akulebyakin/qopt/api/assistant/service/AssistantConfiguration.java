package io.github.akulebyakin.qopt.api.assistant.service;

import java.time.Clock;
import java.util.List;

import io.github.akulebyakin.qopt.api.assistant.persistence.ConversationStore;
import io.github.akulebyakin.qopt.api.assistant.persistence.UsageCounters;
import io.github.akulebyakin.qopt.api.assistant.service.guard.InputGuard;
import io.github.akulebyakin.qopt.api.assistant.service.llm.AnthropicClient;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmClientFactory;
import io.github.akulebyakin.qopt.api.assistant.service.llm.OpenAiCompatibleClient;
import io.github.akulebyakin.qopt.api.assistant.service.tool.AssistantTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.GetProblemTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.GetSuggestionTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.GetVerificationResultTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ListProblemsTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.ListSuggestionsTool;
import io.github.akulebyakin.qopt.api.assistant.service.tool.SummarizePlanChangeTool;
import io.github.akulebyakin.qopt.api.assistant.service.settings.AssistantModels;
import io.github.akulebyakin.qopt.api.assistant.service.settings.ModelProvider;
import io.github.akulebyakin.qopt.api.assistant.service.settings.ModelSettingRows;
import io.github.akulebyakin.qopt.api.assistant.service.settings.ModelSettingsService;
import io.github.akulebyakin.qopt.api.problem.service.ProblemService;
import io.github.akulebyakin.qopt.api.problemtype.service.ProblemTypeCatalog;
import io.github.akulebyakin.qopt.api.project.service.ProjectAccess;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.SecretCipher;
import io.github.akulebyakin.qopt.api.suggestion.service.SuggestionService;
import io.github.akulebyakin.qopt.api.verification.service.VerificationService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Beans of the assistant (ADR 0046). The service, tools and guards always exist, so the operations are in the API
 * document whether the assistant is on or off. Which models answer is decided at every message by
 * {@link AssistantModels} from the environment and the settings an administrator saved (ADR 0054); while no primary
 * model is on, every assistant operation answers 404.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AssistantProperties.class)
public class AssistantConfiguration {

    @Bean
    ListProblemsTool assistantListProblems(ProblemService problems) {
        return new ListProblemsTool(problems);
    }

    @Bean
    GetProblemTool assistantGetProblem(ProblemService problems, ProblemTypeCatalog problemTypes, SuggestionService suggestions) {
        return new GetProblemTool(problems, suggestions);
    }

    @Bean
    ListSuggestionsTool assistantListSuggestions(SuggestionService suggestions) {
        return new ListSuggestionsTool(suggestions);
    }

    @Bean
    GetSuggestionTool assistantGetSuggestion(SuggestionService suggestions, ProblemService problems) {
        return new GetSuggestionTool(suggestions, problems);
    }

    @Bean
    GetVerificationResultTool assistantGetVerificationResult(VerificationService verifications,
            ProblemService problems, ProblemTypeCatalog problemTypes, JsonMapper json) {
        return new GetVerificationResultTool(verifications, problems, json);
    }

    @Bean
    SummarizePlanChangeTool assistantSummarizePlanChange(VerificationService verifications, ProblemService problems, ProblemTypeCatalog problemTypes,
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
    LlmClientFactory assistantClients(JsonMapper json) {
        return settings -> ModelProvider.of(settings.baseUrl()) == ModelProvider.ANTHROPIC
                ? new AnthropicClient(settings, json)
                : new OpenAiCompatibleClient(settings, json);
    }

    @Bean
    SecretCipher assistantSecretCipher(@Value("${qopt.assistant.settings-secret:}") String secret,
            @Value("${qopt.security.oidc.client-secret:}") String clientSecret) {
        return new SecretCipher(secret == null || secret.isBlank() ? clientSecret : secret, SecretCipher.ASSISTANT_KEYS);
    }

    @Bean
    AssistantModels assistantModels(AssistantProperties properties, ModelSettingRows rows, SecretCipher cipher,
            LlmClientFactory clients, AssistantMetrics metrics) {
        return new AssistantModels(properties, rows, cipher, clients, metrics);
    }

    @Bean
    ModelSettingsService assistantModelSettings(AssistantModels models, ModelSettingRows rows, SecretCipher cipher,
            CurrentUser currentUser) {
        return new ModelSettingsService(models, rows, cipher, currentUser);
    }

    @Bean
    @SuppressWarnings("java:S107")
    ConversationService conversationService(AssistantProperties properties, ConversationStore store,
            UsageLimits limits, InputGuard guard, PromptLibrary prompts, AssistantModels models,
            List<AssistantTool> tools, AssistantMetrics metrics, ProblemService problems, ProblemTypeCatalog problemTypes, ProjectAccess access,
            CurrentUser currentUser, ObjectProvider<Tracer> tracer, JsonMapper json, Clock clock) {
        return new ConversationService(properties, store, limits, guard, prompts, models, tools, metrics, problems,
                problemTypes, access, currentUser, tracer, json, clock);
    }

    private static String model(AssistantProperties.Model model) {
        return model.configured() ? model.model() : null;
    }
}
