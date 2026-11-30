package io.github.akulebyakin.qopt.worker.assistant;

import java.util.Optional;

/**
 * A provider of the assistant (ADR 0027). Implementations get the prompt and its SHA-256 and return the raw answer
 * text with what the provider reports about it, or empty when there is no answer. They never get bind values or data
 * rows: the prompt is built from masked SQL and catalog facts only ({@link AssistantPrompt}).
 */
public interface AssistantClient {

    /** Name stored with every answer, e.g. {@code recorded}. */
    String provider();

    Optional<Reply> answer(String prompt, String promptSha256);

    /**
     * @param model        model name and version as the provider reported them
     * @param text         the answer text, expected to be JSON of {@link AssistantAnswer}
     * @param inputTokens  tokens of the prompt; null when unknown
     * @param outputTokens tokens of the answer; null when unknown
     */
    record Reply(String model, String text, Integer inputTokens, Integer outputTokens) {
    }
}
