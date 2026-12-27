package io.github.akulebyakin.qopt.api.assistant.service.llm;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One JSON {@code POST} to a model provider over the JDK {@link HttpClient} and the classification of its failures,
 * shared by the clients of both protocols (ADR 0046, ADR 0096). It uses the system proxy settings, has one timeout for
 * the whole call and never retries; retries and the fallback belong to {@link ModelRouter}.
 */
final class ProviderHttp {

    private static final int MAX_ERROR_TYPE = 300;
    private static final int MAX_TOOL_NAME = 64;

    private final URI endpoint;
    private final Duration timeout;
    private final JsonMapper json;
    private final HttpClient http;

    ProviderHttp(URI endpoint, Duration timeout, JsonMapper json) {
        this.endpoint = endpoint;
        this.timeout = timeout;
        this.json = json;
        this.http = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .proxy(ProxySelector.getDefault())
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    /**
     * Sends the body and returns the JSON of a 200 answer.
     *
     * @throws LlmException for every other outcome
     */
    JsonNode post(JsonNode body, Map<String, String> headers) {
        HttpRequest.Builder request = HttpRequest.newBuilder(endpoint)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        headers.forEach(request::header);
        HttpResponse<String> response;
        try {
            response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) {
            throw new LlmException(LlmException.Kind.TIMEOUT, "no answer within " + timeout, e);
        } catch (IOException e) {
            throw new LlmException(LlmException.Kind.SERVER, "connection failed: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException(LlmException.Kind.TIMEOUT, "interrupted", e);
        }
        int status = response.statusCode();
        if (status == 429) {
            throw new LlmException(LlmException.Kind.RATE_LIMITED, "HTTP 429");
        }
        if (status >= 500) {
            throw new LlmException(LlmException.Kind.SERVER, "HTTP " + status);
        }
        if (status != 200) {
            throw new LlmException(LlmException.Kind.CLIENT, "HTTP " + status + ": " + errorType(response.body()));
        }
        try {
            return json.readTree(response.body());
        } catch (JacksonException e) {
            throw new LlmException(LlmException.Kind.INVALID_RESPONSE, "the response is not JSON");
        }
    }

    /**
     * A tool name in the form every provider accepts. Gemini sometimes calls a tool that does not exist, with a name
     * like {@code get_verification_ret:}; OpenAI and Anthropic refuse a history with such a name (HTTP 400), so the
     * fallback could not answer.
     */
    static String safeName(String name) {
        String safe = name.replaceAll("[^a-zA-Z0-9_-]", "_");
        return safe.isEmpty() ? "unknown" : safe.substring(0, Math.min(safe.length(), MAX_TOOL_NAME));
    }

    /** The provider's error type or code only; the message could echo the request. */
    private String errorType(String body) {
        try {
            JsonNode error = json.readTree(body).path("error");
            String type = error.path("type").asString(error.path("status").asString(error.path("code").asString("")));
            return type.isBlank() ? "error" : type.substring(0, Math.min(type.length(), MAX_ERROR_TYPE));
        } catch (JacksonException e) {
            return "error";
        }
    }
}
