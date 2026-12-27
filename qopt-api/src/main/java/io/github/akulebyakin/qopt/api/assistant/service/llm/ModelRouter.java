package io.github.akulebyakin.qopt.api.assistant.service.llm;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Error policy of a model call (ADR 0046): the primary model; on a timeout, 429 or 5xx one retry of the primary; then
 * the fallback model once (a different vendor in production, so one provider's outage does not stop the assistant);
 * then {@link Unavailable}, which the API answers with 503 {@code ASSISTANT_UNAVAILABLE}. A call that already went to
 * the fallback in the same message stays there ({@code fallbackFirst}), so one answer is not stitched from two models.
 */
public class ModelRouter {

    private static final Logger log = LoggerFactory.getLogger(ModelRouter.class);

    private final LlmClient primary;
    private final Optional<LlmClient> fallback;
    private final Listener listener;

    /** What the router reports to the metrics: one entry per attempt. */
    public interface Listener {
        void attempt(String model, String outcome);

        void fallback(String fromModel, String toModel);
    }

    /** The completion and which model gave it. */
    public record Routed(Completion completion, LlmClient client, boolean fallbackUsed) {
    }

    /** No model answered. */
    public static class Unavailable extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public Unavailable(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public ModelRouter(LlmClient primary, Optional<LlmClient> fallback, Listener listener) {
        this.primary = primary;
        this.fallback = fallback;
        this.listener = listener;
    }

    public String primaryModel() {
        return primary.model();
    }

    public Optional<String> fallbackModel() {
        return fallback.map(LlmClient::model);
    }

    /**
     * @param fallbackFirst true when an earlier call of the same message was answered by the fallback
     */
    public Routed complete(List<ChatMessage> messages, List<ToolSpec> tools, boolean fallbackFirst) {
        return route(client -> client.complete(messages, tools), fallbackFirst);
    }

    /**
     * Like {@link #complete}, but the model has to answer in text.
     *
     * @param tools tools offered earlier in the same message
     */
    public Routed answer(List<ChatMessage> messages, List<ToolSpec> tools, boolean fallbackFirst) {
        return route(client -> client.answer(messages, tools), fallbackFirst);
    }

    private Routed route(Function<LlmClient, Completion> call, boolean fallbackFirst) {
        if (fallbackFirst && fallback.isPresent()) {
            return new Routed(attempt(fallback.get(), call), fallback.get(), true);
        }
        LlmException last;
        try {
            return new Routed(attempt(primary, call), primary, false);
        } catch (LlmException first) {
            last = first;
            if (first.kind().retryable()) {
                try {
                    return new Routed(attempt(primary, call), primary, false);
                } catch (LlmException second) {
                    last = second;
                }
            }
        }
        if (fallback.isEmpty()) {
            throw new Unavailable("primary failed (" + last.kind() + ") and no fallback is configured", last);
        }
        listener.fallback(primary.model(), fallback.get().model());
        log.warn("Assistant model {} failed ({}), asking fallback {}", primary.model(), last.kind(),
                fallback.get().model());
        try {
            return new Routed(attempt(fallback.get(), call), fallback.get(), true);
        } catch (LlmException e) {
            throw new Unavailable("primary failed (" + last.kind() + "), fallback failed (" + e.kind() + ")", e);
        }
    }

    /**
     * Asks the fallback once more after a model answered without text (for example a tool call in the last round,
     * where no tools are offered). Without a fallback the answer stays empty and the caller gives up.
     *
     * @return the fallback's completion, or empty when no fallback is configured
     * @throws Unavailable when the fallback fails too
     */
    public Optional<Routed> fallbackAfterEmptyAnswer(List<ChatMessage> messages, List<ToolSpec> tools) {
        if (fallback.isEmpty()) {
            return Optional.empty();
        }
        listener.fallback(primary.model(), fallback.get().model());
        log.warn("Assistant model {} gave no text, asking fallback {}", primary.model(), fallback.get().model());
        try {
            return Optional.of(new Routed(attempt(fallback.get(), c -> c.answer(messages, tools)),
                    fallback.get(), true));
        } catch (LlmException e) {
            throw new Unavailable("the primary gave no text, fallback failed (" + e.kind() + ")", e);
        }
    }

    private Completion attempt(LlmClient client, Function<LlmClient, Completion> call) {
        try {
            Completion completion = call.apply(client);
            listener.attempt(client.model(), "ok");
            return completion;
        } catch (LlmException e) {
            listener.attempt(client.model(), e.kind().name().toLowerCase(java.util.Locale.ROOT));
            log.warn("Assistant model call failed: model={} kind={} detail={}", client.model(), e.kind(),
                    e.getMessage());
            throw e;
        }
    }
}
