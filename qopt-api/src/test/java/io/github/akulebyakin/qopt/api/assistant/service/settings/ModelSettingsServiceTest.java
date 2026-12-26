package io.github.akulebyakin.qopt.api.assistant.service.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.assistant.ScriptedLlmClient;
import io.github.akulebyakin.qopt.api.assistant.service.AssistantProperties;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmException;
import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.SecretCipher;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.junit.jupiter.api.Test;

class ModelSettingsServiceTest {

    final List<ModelSettingRows.Row> table = new ArrayList<>();
    final ModelSettingRows rows = mock(ModelSettingRows.class);
    final CurrentUser user = mock(CurrentUser.class);
    final List<AssistantProperties.Model> called = new ArrayList<>();
    ScriptedLlmClient client = ScriptedLlmClient.reading("any");

    ModelSettingsServiceTest() {
        when(rows.all()).thenAnswer(i -> List.copyOf(table));
        doAnswer(i -> {
            ModelSettingRows.Row row = i.getArgument(0);
            table.removeIf(r -> r.slot() == row.slot());
            table.add(new ModelSettingRows.Row(row.slot(), row.provider(), row.baseUrl(), row.model(),
                    row.apiKeyEncrypted(), row.apiKeyHint(), row.reasoningEffort(), row.inputUsdPerMillion(),
                    row.outputUsdPerMillion(), row.updatedByUserId(), Instant.now()));
            return null;
        }).when(rows).save(any());
        when(user.id()).thenReturn(Optional.of(7L));
    }

    ModelSettingsService service(SecretCipher cipher) {
        AssistantProperties.Model primary = new AssistantProperties.Model("https://generativelanguage.googleapis.com"
                + "/v1beta/openai", "gemini-env", "env-secret-key", Duration.ofSeconds(20), 0.3, 2.5, null, 1200);
        AssistantProperties.Model none = new AssistantProperties.Model(null, null, null, Duration.ofSeconds(20), 0,
                0, null, 1200);
        AssistantProperties properties = new AssistantProperties(true, primary, none, 2000, Duration.ofHours(24),
                20, 10, 200_000, 4, 6000, List.of());
        AssistantModels models = new AssistantModels(properties, rows, cipher, settings -> {
            called.add(settings);
            return client;
        }, AssistantModelsTest.QUIET);
        return new ModelSettingsService(models, rows, cipher, user);
    }

    static ModelSettingsService.SaveCommand command(ModelProvider provider, String baseUrl, String model,
            String key) {
        return new ModelSettingsService.SaveCommand(provider, baseUrl, model, key, null, new BigDecimal("0.4"),
                new BigDecimal("1.6"));
    }

    @Test
    void theEnvironmentsKeyIsNeverShown() {
        ModelSettingsService.SlotView primary = service(AssistantModelsTest.CIPHER).view().models().getFirst();
        assertThat(primary.source()).isEqualTo(AssistantModels.Source.ENVIRONMENT);
        assertThat(primary.provider()).isEqualTo(ModelProvider.GEMINI);
        assertThat(primary.keySet()).isTrue();
        assertThat(primary.keyHint()).isNull();
        assertThat(primary.toString()).doesNotContain("env-secret-key");
    }

    @Test
    void savesTheKeyEncryptedWithItsLastFourCharacters() {
        ModelSettingsService.SettingsView view = service(AssistantModelsTest.CIPHER).save(ModelSlot.PRIMARY,
                command(ModelProvider.OPENAI, null, "gpt-4.1-mini", " sk-new-key-4321 "));
        ModelSettingRows.Row row = table.getFirst();
        assertThat(row.baseUrl()).isEqualTo("https://api.openai.com/v1");
        assertThat(row.apiKeyHint()).isEqualTo("4321");
        assertThat(AssistantModelsTest.CIPHER.decrypt(row.apiKeyEncrypted())).isEqualTo("sk-new-key-4321");
        assertThat(row.updatedByUserId()).isEqualTo(7L);
        ModelSettingsService.SlotView primary = view.models().getFirst();
        assertThat(primary.source()).isEqualTo(AssistantModels.Source.APPLICATION);
        assertThat(primary.keyHint()).isEqualTo("4321");
        assertThat(view.enabled()).isTrue();
    }

    @Test
    void aBlankKeyKeepsTheStoredOneOnlyForTheSameProvider() {
        ModelSettingsService service = service(AssistantModelsTest.CIPHER);
        service.save(ModelSlot.PRIMARY, command(ModelProvider.OPENAI, null, "gpt-4.1-mini", "sk-new-key-4321"));
        byte[] stored = table.getFirst().apiKeyEncrypted();
        service.save(ModelSlot.PRIMARY, command(ModelProvider.OPENAI, null, "gpt-5-mini", ""));
        assertThat(table.getFirst().apiKeyEncrypted()).isEqualTo(stored);
        assertThat(table.getFirst().model()).isEqualTo("gpt-5-mini");
        assertThatThrownBy(() -> service.save(ModelSlot.PRIMARY,
                command(ModelProvider.ANTHROPIC, null, "claude-haiku-4-5", null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void theStoredKeyIsNeverSentToAnotherAddress() {
        ModelSettingsService service = service(AssistantModelsTest.CIPHER);
        service.save(ModelSlot.PRIMARY, command(ModelProvider.OPENAI, null, "gpt-4.1-mini", "sk-new-key-4321"));

        service.test(ModelSlot.PRIMARY, command(ModelProvider.OPENAI, null, "gpt-4.1-mini", null));
        assertThat(called.getLast().apiKey()).as("same address: the stored key").isEqualTo("sk-new-key-4321");

        service.test(ModelSlot.PRIMARY,
                command(ModelProvider.OPENAI, "https://other.example/v1", "gpt-4.1-mini", null));
        assertThat(called.getLast().apiKey()).as("another address: no key").isNull();

        assertThatThrownBy(() -> service.save(ModelSlot.PRIMARY,
                command(ModelProvider.OPENAI, "https://other.example/v1", "gpt-4.1-mini", "")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThat(table.getFirst().baseUrl()).isEqualTo("https://api.openai.com/v1");
    }

    @Test
    void aCustomServerNeedsItsAddressButNoKey() {
        ModelSettingsService service = service(AssistantModelsTest.CIPHER);
        assertThatThrownBy(() -> service.save(ModelSlot.FALLBACK, command(ModelProvider.CUSTOM, " ", "local", null)))
                .isInstanceOf(ApiException.class);
        service.save(ModelSlot.FALLBACK, command(ModelProvider.CUSTOM, "http://ollama:11434/v1/", "local", null));
        assertThat(table.getFirst().baseUrl()).isEqualTo("http://ollama:11434/v1");
        assertThat(table.getFirst().apiKeyEncrypted()).isNull();
    }

    @Test
    void withoutASecretAKeyIsRefused() {
        assertThatThrownBy(() -> service(new SecretCipher(null, SecretCipher.ASSISTANT_KEYS)).save(ModelSlot.PRIMARY,
                command(ModelProvider.OPENAI, null, "gpt-4.1-mini", "sk-new-key-4321")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ASSISTANT_UNAVAILABLE));
        assertThat(table).isEmpty();
    }

    @Test
    void theTestUsesTheEnvironmentsKeyForItsOwnAddressAndHidesTheKeyInErrors() {
        ModelSettingsService service = service(AssistantModelsTest.CIPHER);
        ModelSettingsService.TestResult ok = service.test(ModelSlot.PRIMARY,
                command(ModelProvider.GEMINI, null, "gemini-env", null));
        assertThat(ok.ok()).isTrue();
        assertThat(called.getLast().apiKey()).isEqualTo("env-secret-key");
        assertThat(table).as("a test saves nothing").isEmpty();

        service.test(ModelSlot.PRIMARY, command(ModelProvider.OPENAI, null, "gpt-4.1-mini", null));
        assertThat(called.getLast().apiKey()).as("another provider does not get the environment's key").isNull();

        client.failWith(LlmException.Kind.CLIENT);
        ModelSettingsService.TestResult failed = service.test(ModelSlot.PRIMARY,
                command(ModelProvider.OPENAI, null, "gpt-4.1-mini", "sk-typed-0000"));
        assertThat(failed.ok()).isFalse();
        assertThat(failed.error()).isEqualTo("CLIENT");
        assertThat(ModelSettingsService.scrub("bad key sk-typed-0000", "sk-typed-0000")).isEqualTo("bad key ***");
    }
}
