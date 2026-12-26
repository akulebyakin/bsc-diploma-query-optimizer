package io.github.akulebyakin.qopt.api.assistant.service.settings;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.assistant.service.AssistantProperties;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmClient;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmClientFactory;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ModelRouter;
import io.github.akulebyakin.qopt.api.security.SecretCipher;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;

/**
 * The models the assistant uses now (ADR 0054). Per slot, a row of {@code assistant_model_setting} that an
 * administrator saved wins over the environment ({@code QOPT_ASSISTANT_*}); a slot without a row keeps the
 * environment's model. The assistant is on when the primary is configured and either
 * {@code QOPT_ASSISTANT_CHAT_ENABLED=true} or the primary was saved in the application, so an administrator can
 * switch it on without touching the deployment. Timeouts and output limits stay in the environment.
 *
 * <p>The table is read at every message (one primary-key read of at most two rows), so a change takes effect at the
 * next message on every instance of qopt-api without a restart; the router is rebuilt only when a row changed. When
 * the database cannot be read, the last router stays in use.
 */
public class AssistantModels {

    private static final Logger log = LoggerFactory.getLogger(AssistantModels.class);

    /** Where a slot's model comes from. */
    public enum Source {
        /** Saved by an administrator in the web interface. */
        APPLICATION,
        /** {@code QOPT_ASSISTANT_*} of the deployment. */
        ENVIRONMENT,
        /** Not configured. */
        NONE
    }

    /** The router and the settings it was built from (prices for the cost meter). */
    public record Active(ModelRouter router, AssistantProperties.Model primary, AssistantProperties.Model fallback,
            Source primarySource, Source fallbackSource) {

        /** Settings of the model that gave an answer. */
        public AssistantProperties.Model settings(boolean fallbackUsed) {
            return fallbackUsed && fallback != null ? fallback : primary;
        }
    }

    /** A slot as it is resolved, with a key that could not be decrypted marked. */
    public record Resolved(AssistantProperties.Model model, Source source, ModelSettingRows.Row row,
            boolean keyUnreadable) {
    }

    private record Cached(String fingerprint, Optional<Active> active) {
    }

    private final AssistantProperties environment;
    private final ModelSettingRows rows;
    private final SecretCipher cipher;
    private final LlmClientFactory clients;
    private final ModelRouter.Listener listener;
    private volatile Cached cached;

    public AssistantModels(AssistantProperties environment, ModelSettingRows rows, SecretCipher cipher,
            LlmClientFactory clients, ModelRouter.Listener listener) {
        this.environment = environment;
        this.rows = rows;
        this.cipher = cipher;
        this.clients = clients;
        this.listener = listener;
    }

    /** The models now, or empty while the assistant is off. */
    public Optional<Active> current() {
        List<ModelSettingRows.Row> saved;
        try {
            saved = rows.all();
        } catch (DataAccessException e) {
            Cached last = cached;
            log.warn("Assistant model settings not readable ({}), keeping {}", e.getClass().getSimpleName(),
                    last == null ? "the environment" : "the last models");
            return last != null ? last.active() : build(List.of());
        }
        String fingerprint = saved.stream().map(r -> r.slot() + "@" + r.updatedAt())
                .collect(Collectors.joining(","));
        Cached last = cached;
        if (last != null && last.fingerprint().equals(fingerprint)) {
            return last.active();
        }
        Optional<Active> active = build(saved);
        cached = new Cached(fingerprint, active);
        active.ifPresentOrElse(a -> log.info("Assistant models: primary {} ({}), fallback {} ({})",
                a.primary().model(), a.primarySource(), a.fallback() == null ? "none" : a.fallback().model(),
                a.fallbackSource()), () -> log.info("Assistant is off: no primary model configured or enabled"));
        return active;
    }

    /** Resolves one slot from the saved rows and the environment, without building a client. */
    public Resolved resolve(ModelSlot slot, List<ModelSettingRows.Row> saved) {
        AssistantProperties.Model env = env(slot);
        Optional<ModelSettingRows.Row> row = saved.stream().filter(r -> r.slot() == slot).findFirst();
        if (row.isPresent()) {
            ModelSettingRows.Row r = row.get();
            String key = null;
            boolean unreadable = false;
            if (r.apiKeyEncrypted() != null) {
                try {
                    key = cipher.decrypt(r.apiKeyEncrypted());
                } catch (IllegalStateException e) {
                    unreadable = true;
                    log.warn("Assistant key of slot {} cannot be decrypted: {}", slot, e.getMessage());
                }
            }
            return new Resolved(model(r.baseUrl(), r.model(), key, env, r.inputUsdPerMillion(),
                    r.outputUsdPerMillion(), r.reasoningEffort()), Source.APPLICATION, r, unreadable);
        }
        return new Resolved(env, env.configured() ? Source.ENVIRONMENT : Source.NONE, null, false);
    }

    /** The environment's settings of a slot (timeouts and output limits of every model come from here). */
    public AssistantProperties.Model env(ModelSlot slot) {
        return slot == ModelSlot.PRIMARY ? environment.primary() : environment.fallback();
    }

    /** Settings of a model with the environment's timeout and output limit for the slot. */
    public static AssistantProperties.Model model(String baseUrl, String model, String key,
            AssistantProperties.Model env, BigDecimal input, BigDecimal output, String effort) {
        return new AssistantProperties.Model(baseUrl, model, key, env.timeout(),
                input == null ? 0 : input.doubleValue(), output == null ? 0 : output.doubleValue(), effort,
                env.maxOutputTokens());
    }

    /** A client for a one-off call (the connection test), outside the router. */
    public LlmClient client(AssistantProperties.Model settings) {
        return clients.create(settings);
    }

    private Optional<Active> build(List<ModelSettingRows.Row> saved) {
        Resolved primary = resolve(ModelSlot.PRIMARY, saved);
        Resolved fallback = resolve(ModelSlot.FALLBACK, saved);
        boolean on = primary.model().configured()
                && (environment.enabled() || primary.source() == Source.APPLICATION);
        if (!on) {
            return Optional.empty();
        }
        Optional<LlmClient> fallbackClient = fallback.model().configured()
                ? Optional.of(clients.create(fallback.model())) : Optional.empty();
        ModelRouter router = new ModelRouter(clients.create(primary.model()), fallbackClient, listener);
        return Optional.of(new Active(router, primary.model(),
                fallbackClient.isPresent() ? fallback.model() : null, primary.source(),
                fallbackClient.isPresent() ? fallback.source() : Source.NONE));
    }
}
