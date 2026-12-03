package io.github.akulebyakin.qopt.api.assistant.service;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import io.github.akulebyakin.qopt.api.assistant.service.llm.ModelRouter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * Meters of the assistant (ADR 0023, 0046; {@code docs/backend/observability.md} section 2.1). Tags hold ids of
 * models, tools and reasons only, never text. The series an alert or panel needs are registered at start-up with 0.
 */
public class AssistantMetrics implements ModelRouter.Listener {

    /** {@code outcome} of {@code qopt.assistant.requests}. */
    public static final String ANSWERED = "answered";
    public static final String REJECTED = "rejected";
    public static final String UNAVAILABLE = "unavailable";
    public static final String FAILED = "error";

    /** {@code reason} of {@code qopt.assistant.rejected}. */
    public static final List<String> REASONS = List.of("empty", "too_long", "injection", "rate_limit", "budget");

    static final String NO_MODEL = "none";

    private final MeterRegistry registry;

    public AssistantMetrics(MeterRegistry registry, String primaryModel, String fallbackModel, List<String> tools) {
        this.registry = registry;
        for (String outcome : List.of(ANSWERED, REJECTED, UNAVAILABLE, FAILED)) {
            requests(outcome, outcome.equals(ANSWERED) && primaryModel != null ? primaryModel : NO_MODEL);
            latency(outcome);
        }
        REASONS.forEach(this::rejectedCounter);
        tools.forEach(t -> toolCounter(t, "ok"));
        fallbackCounter();
        for (String rating : List.of("UP", "DOWN")) {
            feedbackCounter(rating);
        }
        // Arrays.asList, not List.of: either model is null while it is not configured (the assistant is off).
        for (String model : java.util.Arrays.asList(primaryModel, fallbackModel)) {
            if (model != null) {
                tokens(model, "input");
                tokens(model, "output");
                cost(model);
            }
        }
    }

    public void answered(String model, long nanos, long inputTokens, long outputTokens, double costUsd) {
        requests(ANSWERED, model).increment();
        latency(ANSWERED).record(nanos, TimeUnit.NANOSECONDS);
        tokens(model, "input").increment(inputTokens);
        tokens(model, "output").increment(outputTokens);
        cost(model).increment(costUsd);
    }

    /** Tokens and cost of model calls of a message that failed later (they were spent all the same). */
    public void spent(String model, long inputTokens, long outputTokens, double costUsd) {
        tokens(model, "input").increment(inputTokens);
        tokens(model, "output").increment(outputTokens);
        cost(model).increment(costUsd);
    }

    public void rejected(String reason, long nanos) {
        requests(REJECTED, NO_MODEL).increment();
        latency(REJECTED).record(nanos, TimeUnit.NANOSECONDS);
        rejectedCounter(reason).increment();
    }

    public void unavailable(long nanos) {
        requests(UNAVAILABLE, NO_MODEL).increment();
        latency(UNAVAILABLE).record(nanos, TimeUnit.NANOSECONDS);
    }

    public void failed(long nanos) {
        requests(FAILED, NO_MODEL).increment();
        latency(FAILED).record(nanos, TimeUnit.NANOSECONDS);
    }

    public void toolCall(String tool, boolean ok) {
        toolCounter(tool, ok ? "ok" : "error").increment();
    }

    public void feedback(String rating) {
        feedbackCounter(rating).increment();
    }

    @Override
    public void attempt(String model, String outcome) {
        Counter.builder("qopt.assistant.model.calls").description("Model calls of the assistant, retries included")
                .tag("model", model).tag("outcome", outcome).register(registry).increment();
    }

    @Override
    public void fallback(String fromModel, String toModel) {
        fallbackCounter().increment();
    }

    private Counter requests(String outcome, String model) {
        return Counter.builder("qopt.assistant.requests").description("Messages to the assistant by outcome")
                .tag("outcome", outcome).tag("model", model).register(registry);
    }

    private Timer latency(String outcome) {
        return Timer.builder("qopt.assistant.latency").description("Time from message to answer or refusal")
                .tag("outcome", outcome).publishPercentileHistogram().register(registry);
    }

    private Counter tokens(String model, String direction) {
        return Counter.builder("qopt.assistant.tokens").description("Tokens reported by the model provider")
                .tag("model", model).tag("direction", direction).register(registry);
    }

    private Counter cost(String model) {
        return Counter.builder("qopt.assistant.cost.usd").description("Cost by the configured price table")
                .tag("model", model).register(registry);
    }

    private Counter toolCounter(String tool, String outcome) {
        return Counter.builder("qopt.assistant.tool.calls").description("Tool calls of the assistant")
                .tag("tool", tool).tag("outcome", outcome).register(registry);
    }

    private Counter fallbackCounter() {
        return Counter.builder("qopt.assistant.fallback").description("Switches from the primary to the fallback model")
                .register(registry);
    }

    private Counter rejectedCounter(String reason) {
        return Counter.builder("qopt.assistant.rejected").description("Messages refused before any model")
                .tag("reason", reason.toLowerCase(Locale.ROOT)).register(registry);
    }

    private Counter feedbackCounter(String rating) {
        return Counter.builder("qopt.assistant.feedback").description("Thumbs on answers")
                .tag("rating", rating).register(registry);
    }
}
