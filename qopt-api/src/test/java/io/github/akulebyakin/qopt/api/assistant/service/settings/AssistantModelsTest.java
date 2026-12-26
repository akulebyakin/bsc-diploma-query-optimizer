package io.github.akulebyakin.qopt.api.assistant.service.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import io.github.akulebyakin.qopt.api.assistant.ScriptedLlmClient;
import io.github.akulebyakin.qopt.api.assistant.service.AssistantProperties;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ModelRouter;
import io.github.akulebyakin.qopt.api.security.SecretCipher;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

class AssistantModelsTest {

    static final SecretCipher CIPHER = new SecretCipher("a-client-secret-of-32-characters", SecretCipher.ASSISTANT_KEYS);
    static final ModelRouter.Listener QUIET = new ModelRouter.Listener() {
        @Override
        public void attempt(String model, String outcome) {
        }

        @Override
        public void fallback(String fromModel, String toModel) {
        }
    };

    final ModelSettingRows rows = mock(ModelSettingRows.class);
    final List<AssistantProperties.Model> built = new ArrayList<>();

    AssistantModels models(boolean enabled, String primaryModel) {
        AssistantProperties.Model primary = new AssistantProperties.Model(
                primaryModel == null ? null : "https://env/v1", primaryModel, "env-key", Duration.ofSeconds(7), 0.3,
                2.5, null, 900);
        AssistantProperties.Model fallback = new AssistantProperties.Model(null, null, null, Duration.ofSeconds(20),
                0, 0, null, 1200);
        AssistantProperties properties = new AssistantProperties(enabled && primaryModel != null, primary, fallback,
                2000, Duration.ofHours(24), 20, 10, 200_000, 4, 6000, List.of());
        return new AssistantModels(properties, rows, CIPHER, settings -> {
            built.add(settings);
            return ScriptedLlmClient.reading(settings.model());
        }, QUIET);
    }

    static ModelSettingRows.Row row(ModelSlot slot, String model, Instant at) {
        return new ModelSettingRows.Row(slot, ModelProvider.OPENAI, "https://api.openai.com/v1", model,
                CIPHER.encrypt("sk-saved-9876"), "9876", "low", new BigDecimal("0.40"), new BigDecimal("1.60"), 1L,
                at);
    }

    @Test
    void withoutSavedRowsTheEnvironmentDecides() {
        when(rows.all()).thenReturn(List.of());
        assertThat(models(false, "env-model").current()).isEmpty();
        AssistantModels.Active active = models(true, "env-model").current().orElseThrow();
        assertThat(active.router().primaryModel()).isEqualTo("env-model");
        assertThat(active.router().fallbackModel()).isEmpty();
        assertThat(active.primarySource()).isEqualTo(AssistantModels.Source.ENVIRONMENT);
        assertThat(active.fallbackSource()).isEqualTo(AssistantModels.Source.NONE);
    }

    @Test
    void aSavedSlotWinsKeepsTheEnvironmentsLimitsAndSwitchesTheAssistantOn() {
        when(rows.all()).thenReturn(List.of(row(ModelSlot.PRIMARY, "gpt-4.1-mini", Instant.EPOCH)));
        AssistantModels.Active active = models(false, null).current().orElseThrow();
        assertThat(active.router().primaryModel()).isEqualTo("gpt-4.1-mini");
        assertThat(active.primarySource()).isEqualTo(AssistantModels.Source.APPLICATION);
        AssistantProperties.Model used = built.getFirst();
        assertThat(used.apiKey()).isEqualTo("sk-saved-9876");
        assertThat(used.reasoningEffort()).isEqualTo("low");
        assertThat(used.inputUsdPerMillion()).isEqualTo(0.40);
        assertThat(used.timeout()).isEqualTo(Duration.ofSeconds(7));
        assertThat(used.maxOutputTokens()).isEqualTo(900);
        assertThat(active.settings(false).costUsd(1_000_000, 1_000_000)).isEqualTo(2.0);
    }

    @Test
    void aSavedFallbackJoinsThePrimaryOfTheEnvironment() {
        when(rows.all()).thenReturn(List.of(row(ModelSlot.FALLBACK, "gpt-4.1-mini", Instant.EPOCH)));
        AssistantModels.Active active = models(true, "env-model").current().orElseThrow();
        assertThat(active.router().primaryModel()).isEqualTo("env-model");
        assertThat(active.router().fallbackModel()).contains("gpt-4.1-mini");
        assertThat(active.fallbackSource()).isEqualTo(AssistantModels.Source.APPLICATION);
    }

    @Test
    void theRouterIsRebuiltOnlyWhenARowChanged() {
        AssistantModels models = models(true, "env-model");
        when(rows.all()).thenReturn(List.of(row(ModelSlot.PRIMARY, "a", Instant.EPOCH)));
        ModelRouter first = models.current().orElseThrow().router();
        assertThat(models.current().orElseThrow().router()).isSameAs(first);
        when(rows.all()).thenReturn(List.of(row(ModelSlot.PRIMARY, "b", Instant.EPOCH.plusSeconds(1))));
        assertThat(models.current().orElseThrow().router().primaryModel()).isEqualTo("b");
    }

    @Test
    void anUnreadableDatabaseKeepsTheLastModels() {
        AssistantModels models = models(true, "env-model");
        when(rows.all()).thenReturn(List.of(row(ModelSlot.PRIMARY, "a", Instant.EPOCH)));
        ModelRouter first = models.current().orElseThrow().router();
        when(rows.all()).thenThrow(new DataAccessResourceFailureException("down"));
        assertThat(models.current().orElseThrow().router()).isSameAs(first);
    }

    @Test
    void aKeyOfAnotherSecretIsMarkedUnreadable() {
        ModelSettingRows.Row foreign = new ModelSettingRows.Row(ModelSlot.PRIMARY, ModelProvider.OPENAI,
                "https://api.openai.com/v1", "m", new SecretCipher("another-secret-of-enough-length", SecretCipher.ASSISTANT_KEYS).encrypt("k"),
                "k", null, BigDecimal.ZERO, BigDecimal.ZERO, null, Instant.EPOCH);
        AssistantModels.Resolved resolved = models(true, "env-model").resolve(ModelSlot.PRIMARY, List.of(foreign));
        assertThat(resolved.keyUnreadable()).isTrue();
        assertThat(resolved.model().apiKey()).isNull();
    }
}
