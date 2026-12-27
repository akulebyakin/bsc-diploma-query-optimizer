package io.github.akulebyakin.qopt.api.assistant.service.settings;

/**
 * Providers the administration page offers (ADR 0054). Claude at its default address is asked through
 * Anthropic's Messages API (ADR 0096), every other address through the OpenAI-compatible
 * {@code POST {baseUrl}/chat/completions} (ADR 0046); a provider only supplies the default base URL, so a new
 * provider with that protocol needs no code, only {@link #CUSTOM}. The addresses were read from the providers'
 * documentation on 2026-12-17 (docs/ai-assistant/deployment.md).
 */
public enum ModelProvider {
    OPENAI("OpenAI", "https://api.openai.com/v1"),
    GEMINI("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai"),
    ANTHROPIC("Anthropic Claude", "https://api.anthropic.com/v1"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1"),
    /** Any other server with the same protocol; the base URL is required. */
    CUSTOM("Other OpenAI-compatible server", null);

    private final String label;
    private final String baseUrl;

    ModelProvider(String label, String baseUrl) {
        this.label = label;
        this.baseUrl = baseUrl;
    }

    public String label() {
        return label;
    }

    /** Default base URL; {@code null} for {@link #CUSTOM}. */
    public String baseUrl() {
        return baseUrl;
    }

    /** The provider whose default base URL this is, else {@link #CUSTOM} (for settings from the environment). */
    public static ModelProvider of(String url) {
        if (url != null) {
            String normalized = strip(url);
            for (ModelProvider provider : values()) {
                if (provider.baseUrl != null && provider.baseUrl.equals(normalized)) {
                    return provider;
                }
            }
        }
        return CUSTOM;
    }

    /** Base URL without surrounding blanks and trailing slashes. */
    static String strip(String url) {
        String result = url.strip();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
