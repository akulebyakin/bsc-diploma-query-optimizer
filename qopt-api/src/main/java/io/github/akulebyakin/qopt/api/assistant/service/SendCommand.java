package io.github.akulebyakin.qopt.api.assistant.service;

/**
 * A message to send: typed {@code text}, or a {@code template} with the suggestion or the verification it is about.
 *
 * @param language {@code EN} or {@code RU} for a template; null = English. Typed text is detected instead.
 */
public record SendCommand(String text, PromptLibrary.Template template, Long suggestionId, Long verificationId,
        String language) {
}
