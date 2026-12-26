package io.github.akulebyakin.qopt.api.assistant.service.settings;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.assistant.service.AssistantProperties;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ChatMessage;
import io.github.akulebyakin.qopt.api.assistant.service.llm.Completion;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmException;
import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.SecretCipher;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The administration of the assistant's models (ADR 0054): what each slot uses and where it comes from, saving and
 * removing a slot, and a connection test. A key goes in but never comes out: views carry only whether a key is set
 * and its last four characters, and neither the logs nor an error repeat it.
 */
public class ModelSettingsService {

    private static final Logger log = LoggerFactory.getLogger(ModelSettingsService.class);
    private static final int HINT = 4;

    /** The page: whether the assistant is on, whether keys can be stored, and both slots. */
    public record SettingsView(boolean enabled, boolean keysCanBeStored, List<SlotView> models) {
    }

    /** One slot as it is used now. */
    public record SlotView(ModelSlot slot, AssistantModels.Source source, ModelProvider provider, String baseUrl,
            String model, boolean keySet, String keyHint, boolean keyUnreadable, String reasoningEffort,
            BigDecimal inputUsdPerMillion, BigDecimal outputUsdPerMillion, Instant updatedAt) {
    }

    /**
     * What an administrator typed. {@code baseUrl} blank = the provider's default (required for CUSTOM);
     * {@code apiKey} blank = keep the stored key of the slot (allowed only while the provider stays the same).
     */
    public record SaveCommand(ModelProvider provider, String baseUrl, String model, String apiKey,
            String reasoningEffort, BigDecimal inputUsdPerMillion, BigDecimal outputUsdPerMillion) {

        @Override
        public String toString() {
            // never print the key
            return "SaveCommand[provider=" + provider + ", model=" + model + "]";
        }
    }

    /** Outcome of one test call. */
    public record TestResult(boolean ok, String model, long latencyMs, String error, String detail) {
    }

    private final AssistantModels models;
    private final ModelSettingRows rows;
    private final SecretCipher cipher;
    private final CurrentUser currentUser;

    public ModelSettingsService(AssistantModels models, ModelSettingRows rows, SecretCipher cipher,
            CurrentUser currentUser) {
        this.models = models;
        this.rows = rows;
        this.cipher = cipher;
        this.currentUser = currentUser;
    }

    public SettingsView view() {
        List<ModelSettingRows.Row> saved = rows.all();
        return new SettingsView(models.current().isPresent(), cipher.available(),
                List.of(slot(ModelSlot.PRIMARY, saved), slot(ModelSlot.FALLBACK, saved)));
    }

    /**
     * Saves a slot; the next message uses it.
     *
     * @throws ApiException {@code VALIDATION_FAILED} for a custom server without a base URL or a new provider without
     *                      a key; {@code ASSISTANT_UNAVAILABLE} when no secret to encrypt keys is configured
     */
    public SettingsView save(ModelSlot slot, SaveCommand command) {
        Optional<ModelSettingRows.Row> stored = stored(slot);
        String baseUrl = baseUrl(command);
        byte[] key;
        String hint;
        String typed = blankToNull(command.apiKey());
        if (typed != null) {
            if (!cipher.available()) {
                throw new ApiException(ErrorCode.ASSISTANT_UNAVAILABLE, "no secret to encrypt the key is configured "
                        + "(QOPT_ASSISTANT_SETTINGS_SECRET or QOPT_API_CLIENT_SECRET, at least "
                        + SecretCipher.MIN_SECRET_LENGTH + " characters)");
            }
            key = cipher.encrypt(typed);
            hint = typed.substring(Math.max(0, typed.length() - HINT));
        } else if (stored.isPresent() && keepsStoredKey(stored.get(), command.provider(), baseUrl)) {
            key = stored.get().apiKeyEncrypted();
            hint = stored.get().apiKeyHint();
        } else if (command.provider() == ModelProvider.CUSTOM) {
            key = null;
            hint = null;
        } else {
            throw fieldError("apiKey", FieldErrorCode.REQUIRED);
        }
        Long user = currentUser.id().orElse(null);
        rows.save(new ModelSettingRows.Row(slot, command.provider(), baseUrl, command.model().strip(), key, hint,
                blankToNull(command.reasoningEffort()), price(command.inputUsdPerMillion()),
                price(command.outputUsdPerMillion()), user, null));
        log.info("Assistant {} model set by user {}: provider={} model={} key={}", slot, user, command.provider(),
                command.model().strip(), typed != null ? "new" : key != null ? "kept" : "none");
        return view();
    }

    /** Removes a slot; the slot falls back to the environment. Removing a slot without a row changes nothing. */
    public SettingsView remove(ModelSlot slot) {
        if (rows.delete(slot)) {
            log.info("Assistant {} model removed by user {}; the environment decides again", slot,
                    currentUser.id().orElse(null));
        }
        return view();
    }

    /**
     * One request without tools to the model the form describes, before it is saved. A blank key uses the slot's
     * stored key (same provider and base URL) or the environment's (same base URL), so a saved model can be tested again.
     */
    public TestResult test(ModelSlot slot, SaveCommand command) {
        String baseUrl = baseUrl(command);
        String key = blankToNull(command.apiKey());
        if (key == null) {
            key = existingKey(slot, command.provider(), baseUrl);
        }
        AssistantProperties.Model settings = AssistantModels.model(baseUrl, command.model().strip(), key,
                models.env(slot), command.inputUsdPerMillion(), command.outputUsdPerMillion(),
                blankToNull(command.reasoningEffort()));
        long started = System.nanoTime();
        try {
            Completion completion = models.client(settings).complete(List.of(
                    ChatMessage.system("This is a connection test. Answer with the single word OK."),
                    ChatMessage.user("Connection test")), List.of());
            long ms = (System.nanoTime() - started) / 1_000_000;
            log.info("Assistant {} model test: model={} ok in {} ms", slot, settings.model(), ms);
            return new TestResult(true, completion.model() != null ? completion.model() : settings.model(), ms,
                    null, null);
        } catch (LlmException e) {
            long ms = (System.nanoTime() - started) / 1_000_000;
            log.info("Assistant {} model test: model={} failed ({})", slot, settings.model(), e.kind());
            return new TestResult(false, null, ms, e.kind().name(), scrub(e.getMessage(), key));
        } catch (IllegalArgumentException e) {
            return new TestResult(false, null, 0, "INVALID_SETTINGS", scrub(e.getMessage(), key));
        }
    }

    private SlotView slot(ModelSlot slot, List<ModelSettingRows.Row> saved) {
        AssistantModels.Resolved resolved = models.resolve(slot, saved);
        ModelSettingRows.Row row = resolved.row();
        AssistantProperties.Model m = resolved.model();
        if (row != null) {
            return new SlotView(slot, resolved.source(), row.provider(), row.baseUrl(), row.model(),
                    row.apiKeyEncrypted() != null, row.apiKeyHint(), resolved.keyUnreadable(), row.reasoningEffort(),
                    row.inputUsdPerMillion(), row.outputUsdPerMillion(), row.updatedAt());
        }
        if (resolved.source() == AssistantModels.Source.NONE) {
            return new SlotView(slot, resolved.source(), null, null, null, false, null, false, null, null, null,
                    null);
        }
        // from the environment: the key's characters stay there
        return new SlotView(slot, resolved.source(), ModelProvider.of(m.baseUrl()), m.baseUrl(), m.model(),
                m.apiKey() != null && !m.apiKey().isBlank(), null, false, blankToNull(m.reasoningEffort()),
                BigDecimal.valueOf(m.inputUsdPerMillion()), BigDecimal.valueOf(m.outputUsdPerMillion()), null);
    }

    private Optional<ModelSettingRows.Row> stored(ModelSlot slot) {
        return rows.all().stream().filter(r -> r.slot() == slot).findFirst();
    }

    private String existingKey(ModelSlot slot, ModelProvider provider, String baseUrl) {
        Optional<ModelSettingRows.Row> stored = stored(slot);
        if (stored.isPresent()) {
            ModelSettingRows.Row row = stored.get();
            if (keepsStoredKey(row, provider, baseUrl) && cipher.available()) {
                try {
                    return cipher.decrypt(row.apiKeyEncrypted());
                } catch (IllegalStateException e) {
                    return null;
                }
            }
            return null;
        }
        AssistantProperties.Model env = models.env(slot);
        return env.configured() && ModelProvider.strip(env.baseUrl()).equals(baseUrl) ? env.apiKey() : null;
    }

    /**
     * A stored key is used again only for the same provider and the same address: otherwise a changed base URL would
     * send the saved key to a server the key was never meant for (security review 2026-12-21).
     */
    private static boolean keepsStoredKey(ModelSettingRows.Row row, ModelProvider provider, String baseUrl) {
        return row.provider() == provider && row.apiKeyEncrypted() != null && row.baseUrl() != null
                && row.baseUrl().equals(baseUrl);
    }

    private static String baseUrl(SaveCommand command) {
        String typed = blankToNull(command.baseUrl());
        if (typed == null) {
            if (command.provider().baseUrl() == null) {
                throw fieldError("baseUrl", FieldErrorCode.REQUIRED);
            }
            return command.provider().baseUrl();
        }
        return ModelProvider.strip(typed);
    }

    private static BigDecimal price(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** A provider's error text with the key removed, in case the provider repeated it. */
    static String scrub(String text, String key) {
        if (text == null) {
            return null;
        }
        return key == null || key.length() < HINT ? text : text.replace(key, "***");
    }

    private static ApiException fieldError(String field, FieldErrorCode code) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, null,
                Map.of(ProblemFactory.FIELD_ERRORS, List.of(new ProblemFactory.FieldErrorItem(field, code))));
    }
}
