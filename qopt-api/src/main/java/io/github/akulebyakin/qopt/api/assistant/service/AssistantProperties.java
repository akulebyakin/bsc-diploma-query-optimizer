package io.github.akulebyakin.qopt.api.assistant.service;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the query tuning assistant ({@code qopt.assistant.chat.*}, environment {@code QOPT_ASSISTANT_*}, ADR
 * 0046). Off by default; while off, every assistant operation answers 404 and the web interface shows nothing. Model
 * ids, addresses, keys and prices are configuration only: nothing about a provider is written in the code.
 *
 * @param enabled            the assistant answers only when true
 * @param primary            the model asked first
 * @param fallback           the model asked when the primary fails after its retry; disabled when its model is blank
 * @param maxMessageLength   longest user message in characters after normalization
 * @param historyTtl         lifetime of a conversation in Redis, renewed by every message
 * @param historyMessages    messages of a conversation kept and sent to the model (the oldest are dropped)
 * @param requestsPerMinute  messages a user may send per minute (all conversations together)
 * @param dailyTokenBudget   input plus output tokens a user may spend per UTC day
 * @param maxToolRounds      model calls per message, the last one without tools
 * @param toolResultChars    longest tool result sent to the model; longer results are cut with a note
 * @param injectionPatterns  regular expressions (case-insensitive, Unicode) that refuse a message before any model
 */
@ConfigurationProperties("qopt.assistant.chat")
public record AssistantProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue Model primary,
        @DefaultValue Model fallback,
        @DefaultValue("2000") int maxMessageLength,
        @DefaultValue("24h") Duration historyTtl,
        @DefaultValue("20") int historyMessages,
        @DefaultValue("10") int requestsPerMinute,
        @DefaultValue("200000") long dailyTokenBudget,
        @DefaultValue("4") int maxToolRounds,
        @DefaultValue("6000") int toolResultChars,
        List<String> injectionPatterns) {

    public AssistantProperties {
        injectionPatterns = injectionPatterns == null ? List.of() : List.copyOf(injectionPatterns);
        if (maxMessageLength < 1 || historyMessages < 2 || requestsPerMinute < 1 || dailyTokenBudget < 1
                || maxToolRounds < 1 || toolResultChars < 200) {
            throw new IllegalArgumentException("qopt.assistant.chat: limits must be positive (history at least 2, "
                    + "tool results at least 200 characters)");
        }
        if (enabled && !primary.configured()) {
            throw new IllegalArgumentException("qopt.assistant.chat.enabled=true needs QOPT_ASSISTANT_BASE_URL and "
                    + "QOPT_ASSISTANT_MODEL");
        }
    }

    /**
     * One model behind an OpenAI-compatible chat-completions endpoint.
     *
     * @param baseUrl           e.g. {@code https://api.openai.com/v1}; {@code /chat/completions} is appended
     * @param model             model id as the provider names it
     * @param apiKey            sent as {@code Authorization: Bearer}; from the environment only, never logged
     * @param timeout           whole request, connection included
     * @param inputUsdPerMillion  price of a million input tokens, for the cost meter; 0 when unknown
     * @param outputUsdPerMillion price of a million output tokens
     * @param reasoningEffort   {@code reasoning_effort} of the request; blank = not sent
     * @param maxOutputTokens   {@code max_completion_tokens} of the request
     */
    public record Model(
            String baseUrl,
            String model,
            String apiKey,
            @DefaultValue("20s") Duration timeout,
            @DefaultValue("0") double inputUsdPerMillion,
            @DefaultValue("0") double outputUsdPerMillion,
            String reasoningEffort,
            @DefaultValue("1200") int maxOutputTokens) {

        public Model {
            if (maxOutputTokens < 1 || timeout == null || timeout.isNegative() || timeout.isZero()) {
                throw new IllegalArgumentException("qopt.assistant.chat model: timeout and max-output-tokens must be "
                        + "positive");
            }
        }

        /** True when the model can be called. */
        public boolean configured() {
            return baseUrl != null && !baseUrl.isBlank() && model != null && !model.isBlank();
        }

        /** Cost of a call in US dollars by the configured prices. */
        public double costUsd(long inputTokens, long outputTokens) {
            return (inputTokens * inputUsdPerMillion + outputTokens * outputUsdPerMillion) / 1_000_000d;
        }

        @Override
        public String toString() {
            // never print the key
            return "Model[baseUrl=" + baseUrl + ", model=" + model + ", apiKey=" + (apiKey == null || apiKey.isBlank()
                    ? "<none>" : "<set>") + "]";
        }
    }
}
